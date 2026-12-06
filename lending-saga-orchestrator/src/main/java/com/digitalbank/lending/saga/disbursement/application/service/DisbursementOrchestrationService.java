package com.digitalbank.lending.saga.disbursement.application.service;

import com.digitalbank.lending.saga.disbursement.application.port.in.ExecuteDisbursementUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.out.CheckCoreStatusPort;
import com.digitalbank.lending.saga.disbursement.application.port.out.CollectDisbursementFeePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementPreparation;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementUnknownReason;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreStatusRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisburseThroughCorePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRetryReason;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeRefundRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeRefundResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeRefundRetryReason;
import com.digitalbank.lending.saga.disbursement.application.port.out.RefundDisbursementFeePort;
import com.digitalbank.lending.saga.disbursement.domain.CoreStatusPollInterval;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementExecutionStatus;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementFee;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.disbursement.domain.OperatorReviewDeadline;
import com.digitalbank.lending.saga.disbursement.domain.OperatorReviewReason;
import com.digitalbank.lending.saga.disbursement.domain.StaleDisbursementTransactionException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Runs the next step of one claimed disbursement transaction and saves the result.
 *
 * <p>The step depends on the transaction status. A new transaction collects its fee. A transaction
 * with the fee collected sends the transfer to the core system, at most once. A transaction whose
 * core transfer has started only asks for its status. A definitive rejection starts a fee
 * refund. The ticket and application fail together after the refund is confirmed.</p>
 *
 * <p>It is not transactional on purpose. A call to another system must run outside any database
 * transaction. Each save uses a short transaction in {@link DisbursementExecutionTransaction}.
 * The class assumes the worker has just claimed the transaction.</p>
 *
 * <p>Automatic work has a deadline from the creation of the ticket. After it, a core result that
 * is still unknown, or a refund that is still unconfirmed, is not tried again: the ticket keeps its
 * status and waits for an operator. A refund request that the fee service refuses waits for an
 * operator at once, because the same request cannot succeed. Waiting for an operator never fails
 * the application, never resends the transfer and never refunds without a confirmation.</p>
 *
 * <p>If the worker loses its claim after a booking or refund succeeded, it logs a warning.
 * A later claim checks the same transfer or retries the refund with the saved operation ID.
 * The worker handles other save errors. Logs never contain the account, an amount or a token.</p>
 */
@Component
final class DisbursementOrchestrationService implements ExecuteDisbursementUseCase {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(DisbursementOrchestrationService.class);

    private final LoanApplicationStore loanApplicationStore;
    private final CollectDisbursementFeePort feePort;
    private final RefundDisbursementFeePort refundPort;
    private final DisbursementFee fee;
    private final DisburseThroughCorePort corePort;
    private final CheckCoreStatusPort coreStatusPort;
    private final CoreStatusPollInterval coreStatusPollInterval;
    private final OperatorReviewDeadline operatorReviewDeadline;
    private final DisbursementExecutionTransaction transaction;
    private final Clock clock;

    DisbursementOrchestrationService(
            LoanApplicationStore loanApplicationStore,
            CollectDisbursementFeePort feePort,
            RefundDisbursementFeePort refundPort,
            DisbursementFee fee,
            DisburseThroughCorePort corePort,
            CheckCoreStatusPort coreStatusPort,
            CoreStatusPollInterval coreStatusPollInterval,
            OperatorReviewDeadline operatorReviewDeadline,
            DisbursementExecutionTransaction transaction,
            Clock clock) {
        this.loanApplicationStore = loanApplicationStore;
        this.feePort = feePort;
        this.refundPort = refundPort;
        this.fee = fee;
        this.corePort = corePort;
        this.coreStatusPort = coreStatusPort;
        this.coreStatusPollInterval = coreStatusPollInterval;
        this.operatorReviewDeadline = operatorReviewDeadline;
        this.transaction = transaction;
        this.clock = clock;
    }

    @Override
    public void execute(DisbursementTransaction ticket) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("A disbursement step must start outside a transaction");
        }

        switch (ticket.executionStatus()) {
            case INIT -> collectFee(ticket);
            case FEE_COLLECTED -> disburseThroughCore(ticket);
            case CORE_DISBURSING, CORE_TIMEOUT_UNKNOWN -> checkCoreStatus(ticket);
            case FEE_REFUNDING -> refundFee(ticket);
            default -> throw new IllegalStateException(
                    "The disbursement transaction has no step for status "
                            + ticket.executionStatus());
        }
    }

    private void collectFee(DisbursementTransaction ticket) {
        LoanApplicationData application =
                loanApplicationStore.findById(ticket.loanApplicationId()).orElse(null);
        if (application == null
                || application.applicationStatus() != LoanApplicationStatus.DISBURSING) {
            logApplicationNotReady(ticket, application);
            return;
        }

        FeeCollectionRequest request = new FeeCollectionRequest(
                ticket.feeOperationId(),
                ticket.loanApplicationId(),
                application.settlementAccountId(),
                fee,
                ticket.correlationId());

        FeeCollectionResult result = feePort.collect(request);

        switch (result) {
            case FeeCollectionResult.Collected collected -> {
                transaction.recordFeeCollected(
                        ticket, collected.feeTransactionRef(), Instant.now(clock));
                logResult(ticket, "FEE_COLLECTED");
            }
            case FeeCollectionResult.Declined declined -> {
                transaction.recordFeeDeclined(ticket, application, Instant.now(clock));
                logResult(ticket, "FEE_DECLINED");
            }
            case FeeCollectionResult.Retryable retryable -> logRetry(ticket, retryable.reason());
        }
    }

    private void disburseThroughCore(DisbursementTransaction ticket) {
        LoanApplicationData application =
                loanApplicationStore.findById(ticket.loanApplicationId()).orElse(null);
        if (application == null
                || application.applicationStatus() != LoanApplicationStatus.DISBURSING) {
            logCoreApplicationNotReady(ticket, application);
            return;
        }

        // The token comes before the mark. A token error then sends nothing and leaves no mark.
        if (!(corePort.prepare() instanceof CoreDisbursementPreparation.Ready ready)) {
            logCoreUnavailable(ticket);
            return;
        }

        // The mark is committed before the order is sent. Later saves use the ticket it returns.
        DisbursementTransaction dispatched =
                transaction.recordCoreDispatching(ticket, Instant.now(clock));

        CoreDisbursementRequest request = new CoreDisbursementRequest(
                dispatched.coreTraceNo(),
                application.settlementAccountId(),
                application.approvedAmount(),
                dispatched.correlationId());

        switch (corePort.send(ready.prepared(), request)) {
            case CoreDisbursementResult.Booked booked ->
                    saveBooked(dispatched, application, booked);
            case CoreDisbursementResult.Rejected rejected -> saveRejected(dispatched, rejected);
            case CoreDisbursementResult.Unknown unknown -> saveUnknown(dispatched, unknown);
        }
    }

    /**
     * The order may already be at the core system, so this step only asks. It saves no mark first,
     * so the saves use the claimed ticket.
     */
    private void checkCoreStatus(DisbursementTransaction ticket) {
        LoanApplicationData application =
                loanApplicationStore.findById(ticket.loanApplicationId()).orElse(null);
        if (application == null
                || application.applicationStatus() != LoanApplicationStatus.DISBURSING) {
            logStatusCheckApplicationNotReady(ticket, application);
            return;
        }

        CoreStatusRequest request =
                new CoreStatusRequest(ticket.coreTraceNo(), ticket.correlationId());

        switch (coreStatusPort.check(request)) {
            case CoreDisbursementResult.Booked booked -> saveBooked(ticket, application, booked);
            case CoreDisbursementResult.Rejected rejected -> saveRejected(ticket, rejected);
            case CoreDisbursementResult.Unknown unknown -> saveUnknown(ticket, unknown);
        }
    }

    private void saveRejected(
            DisbursementTransaction ticket, CoreDisbursementResult.Rejected rejected) {
        transaction.recordCoreRejected(ticket, rejected.rejectionCode(), Instant.now(clock));
        LOGGER.warn(
                "Core rejected the transfer. The ticket waits for a fee refund. "
                        + "applicationId={}, ticketId={}, correlationId={}, coreTraceNo={}, "
                        + "rejectionCode={}",
                ticket.loanApplicationId(), ticket.disbursementTransactionId(),
                ticket.correlationId(), ticket.coreTraceNo(), rejected.rejectionCode());
    }

    private void refundFee(DisbursementTransaction ticket) {
        LoanApplicationData application =
                loanApplicationStore.findById(ticket.loanApplicationId()).orElse(null);
        if (application == null
                || application.applicationStatus() != LoanApplicationStatus.DISBURSING) {
            LOGGER.error(
                    "Fee not refunded because the loan application is not disbursing. "
                            + "applicationId={}, ticketId={}, correlationId={}, "
                            + "applicationStatus={}",
                    ticket.loanApplicationId(), ticket.disbursementTransactionId(),
                    ticket.correlationId(),
                    application == null ? "MISSING" : application.applicationStatus());
            return;
        }

        FeeRefundRequest request = new FeeRefundRequest(
                ticket.refundOperationId(), ticket.feeOperationId(), ticket.loanApplicationId(),
                fee, ticket.correlationId());

        switch (refundPort.refund(request)) {
            case FeeRefundResult.Refunded refunded -> saveRefunded(ticket, application, refunded);
            case FeeRefundResult.RequestRejected rejected ->
                    waitForOperator(ticket, OperatorReviewReason.FEE_REFUND_REQUEST_REJECTED);
            case FeeRefundResult.Retryable retryable -> {
                if (operatorReviewDeadline.hasPassed(ticket, Instant.now(clock))) {
                    waitForOperator(ticket, OperatorReviewReason.FEE_REFUND_UNCONFIRMED);
                } else {
                    logRefundRetry(ticket, retryable.reason());
                }
            }
        }
    }

    private void saveRefunded(
            DisbursementTransaction ticket,
            LoanApplicationData application,
            FeeRefundResult.Refunded refunded) {
        try {
            transaction.recordFeeRefunded(
                    ticket, refunded.feeRefundRef(), application, Instant.now(clock));
        } catch (StaleDisbursementTransactionException exception) {
            LOGGER.warn(
                    "The fee was refunded, but the worker lost the claim before saving. "
                            + "applicationId={}, ticketId={}, correlationId={}, "
                            + "refundOperationId={}",
                    ticket.loanApplicationId(), ticket.disbursementTransactionId(),
                    ticket.correlationId(), ticket.refundOperationId());
            return;
        }
        logResult(ticket, "FEE_REFUNDED");
    }

    private void logRefundRetry(DisbursementTransaction ticket, FeeRefundRetryReason reason) {
        String message = "The fee refund is unconfirmed. The ticket is tried again later. "
                + "applicationId={}, ticketId={}, correlationId={}, refundOperationId={}, "
                + "reason={}";
        if (reason == FeeRefundRetryReason.TIMEOUT || reason == FeeRefundRetryReason.UNAVAILABLE) {
            LOGGER.warn(message, ticket.loanApplicationId(), ticket.disbursementTransactionId(),
                    ticket.correlationId(), ticket.refundOperationId(), reason);
        } else {
            LOGGER.error(message, ticket.loanApplicationId(), ticket.disbursementTransactionId(),
                    ticket.correlationId(), ticket.refundOperationId(), reason);
        }
    }

    /**
     * The money has moved. A stale save is not an error here: the order must not be sent again,
     * and a later status check can save the same result.
     */
    private void saveBooked(
            DisbursementTransaction ticket,
            LoanApplicationData application,
            CoreDisbursementResult.Booked booked) {
        try {
            transaction.recordCoreBooked(
                    ticket, booked.coreReferenceNo(), application, Instant.now(clock));
        } catch (StaleDisbursementTransactionException exception) {
            LOGGER.warn(
                    "Core booked the transfer, but the result was not saved. "
                            + "The ticket keeps its status and is checked again. "
                            + "applicationId={}, ticketId={}, correlationId={}, coreTraceNo={}, "
                            + "ticketStatus={}",
                    ticket.loanApplicationId(),
                    ticket.disbursementTransactionId(),
                    ticket.correlationId(),
                    ticket.coreTraceNo(),
                    ticket.executionStatus());
            return;
        }
        logCoreSaved(ticket, "BOOKED");
    }

    /**
     * Expected problems log a warning. Other problems log an error, because a person may need to
     * check the setup or the core system.
     */
    private void saveUnknown(
            DisbursementTransaction ticket,
            CoreDisbursementResult.Unknown unknown) {
        Instant now = Instant.now(clock);
        // Only a ticket that is already waiting for a check can stop. A transfer that was just
        // sent always gets at least one status check first.
        if (ticket.executionStatus() == DisbursementExecutionStatus.CORE_TIMEOUT_UNKNOWN
                && operatorReviewDeadline.hasPassed(ticket, now)) {
            waitForOperator(ticket, OperatorReviewReason.CORE_OUTCOME_UNRESOLVED);
            return;
        }
        Instant nextAttemptAt = coreStatusPollInterval.nextAttemptAt(now);
        transaction.recordCoreOutcomeUnknown(ticket, nextAttemptAt, now);

        CoreDisbursementUnknownReason reason = unknown.reason();
        boolean expected = reason == CoreDisbursementUnknownReason.TIMEOUT
                || reason == CoreDisbursementUnknownReason.TRANSPORT_FAILURE
                || reason == CoreDisbursementUnknownReason.NOT_FOUND;
        String message = "Core result is unknown. The ticket waits for a check. "
                + "applicationId={}, ticketId={}, correlationId={}, coreTraceNo={}, "
                + "ticketStatus={}, outcome={}, nextAttemptAt={}";

        if (expected) {
            LOGGER.warn(message, ticket.loanApplicationId(), ticket.disbursementTransactionId(),
                    ticket.correlationId(), ticket.coreTraceNo(), ticket.executionStatus(),
                    reason, nextAttemptAt);
        } else {
            LOGGER.error(message, ticket.loanApplicationId(), ticket.disbursementTransactionId(),
                    ticket.correlationId(), ticket.coreTraceNo(), ticket.executionStatus(),
                    reason, nextAttemptAt);
        }
    }

    /**
     * Leaves the ticket for an operator. A lost claim is passed to the worker like any stale
     * save: the next worker that holds the ticket decides again.
     */
    private void waitForOperator(DisbursementTransaction ticket, OperatorReviewReason reason) {
        transaction.recordOperatorReview(ticket, reason, Instant.now(clock));
        LOGGER.error(
                "Automatic work stopped. The ticket waits for an operator. "
                        + "applicationId={}, ticketId={}, correlationId={}, ticketStatus={}, "
                        + "coreTraceNo={}, refundOperationId={}, reason={}",
                ticket.loanApplicationId(), ticket.disbursementTransactionId(),
                ticket.correlationId(), ticket.executionStatus(), ticket.coreTraceNo(),
                ticket.refundOperationId(), reason);
    }

    private void logApplicationNotReady(
            DisbursementTransaction ticket,
            LoanApplicationData application) {
        LOGGER.error(
                "Fee not collected because the loan application is not disbursing. "
                        + "applicationId={}, ticketId={}, correlationId={}, ticketStatus={}, "
                        + "applicationStatus={}",
                ticket.loanApplicationId(),
                ticket.disbursementTransactionId(),
                ticket.correlationId(),
                ticket.executionStatus(),
                application == null ? "MISSING" : application.applicationStatus());
    }

    private void logCoreApplicationNotReady(
            DisbursementTransaction ticket,
            LoanApplicationData application) {
        LOGGER.error(
                "Core transfer not sent because the loan application is not disbursing. "
                        + "applicationId={}, ticketId={}, correlationId={}, ticketStatus={}, "
                        + "applicationStatus={}",
                ticket.loanApplicationId(),
                ticket.disbursementTransactionId(),
                ticket.correlationId(),
                ticket.executionStatus(),
                application == null ? "MISSING" : application.applicationStatus());
    }

    private void logStatusCheckApplicationNotReady(
            DisbursementTransaction ticket,
            LoanApplicationData application) {
        LOGGER.error(
                "Core status not checked because the loan application is not disbursing. "
                        + "applicationId={}, ticketId={}, correlationId={}, coreTraceNo={}, "
                        + "ticketStatus={}, applicationStatus={}",
                ticket.loanApplicationId(),
                ticket.disbursementTransactionId(),
                ticket.correlationId(),
                ticket.coreTraceNo(),
                ticket.executionStatus(),
                application == null ? "MISSING" : application.applicationStatus());
    }

    private void logCoreUnavailable(DisbursementTransaction ticket) {
        LOGGER.error(
                "Core transfer not sent because no service token is available. "
                        + "The ticket is tried again after its lease ends. "
                        + "applicationId={}, ticketId={}, correlationId={}, ticketStatus={}",
                ticket.loanApplicationId(),
                ticket.disbursementTransactionId(),
                ticket.correlationId(),
                ticket.executionStatus());
    }

    private void logCoreSaved(DisbursementTransaction ticket, String outcome) {
        LOGGER.info(
                "Core result saved. applicationId={}, ticketId={}, correlationId={}, "
                        + "coreTraceNo={}, ticketStatus={}, outcome={}",
                ticket.loanApplicationId(),
                ticket.disbursementTransactionId(),
                ticket.correlationId(),
                ticket.coreTraceNo(),
                ticket.executionStatus(),
                outcome);
    }

    private void logResult(DisbursementTransaction ticket, String outcome) {
        LOGGER.info(
                "Fee result saved. applicationId={}, ticketId={}, correlationId={}, "
                        + "ticketStatus={}, outcome={}",
                ticket.loanApplicationId(),
                ticket.disbursementTransactionId(),
                ticket.correlationId(),
                ticket.executionStatus(),
                outcome);
    }

    /**
     * Expected problems log a warning. A problem of unknown kind logs an error, because it may
     * need a person to look at it.
     */
    private void logRetry(DisbursementTransaction ticket, FeeCollectionRetryReason reason) {
        boolean expected = reason == FeeCollectionRetryReason.TIMEOUT
                || reason == FeeCollectionRetryReason.UNAVAILABLE;
        String message = "Fee not collected. The fee will be tried again later. "
                + "applicationId={}, ticketId={}, correlationId={}, ticketStatus={}, outcome={}";

        if (expected) {
            LOGGER.warn(message, ticket.loanApplicationId(), ticket.disbursementTransactionId(),
                    ticket.correlationId(), ticket.executionStatus(), reason);
        } else {
            LOGGER.error(message, ticket.loanApplicationId(), ticket.disbursementTransactionId(),
                    ticket.correlationId(), ticket.executionStatus(), reason);
        }
    }
}
