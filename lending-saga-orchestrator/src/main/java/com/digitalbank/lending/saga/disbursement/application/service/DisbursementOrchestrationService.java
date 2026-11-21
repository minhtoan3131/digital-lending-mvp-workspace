package com.digitalbank.lending.saga.disbursement.application.service;

import com.digitalbank.lending.saga.disbursement.application.port.in.ExecuteDisbursementUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.out.CollectDisbursementFeePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.FeeCollectionRetryReason;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementFee;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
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
 * Collects the fee for one claimed disbursement transaction and saves the result.
 *
 * <p>It is not transactional on purpose. The fee call must run outside any database transaction.
 * Each save uses a short transaction in {@link DisbursementExecutionTransaction}. The class
 * assumes the transaction is a new one that the worker has just claimed.</p>
 *
 * <p>It does not catch save errors. The worker handles them. Logs never contain the account, the
 * fee amount or a token.</p>
 */
@Component
final class DisbursementOrchestrationService implements ExecuteDisbursementUseCase {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(DisbursementOrchestrationService.class);

    private final LoanApplicationStore loanApplicationStore;
    private final CollectDisbursementFeePort feePort;
    private final DisbursementFee fee;
    private final DisbursementExecutionTransaction transaction;
    private final Clock clock;

    DisbursementOrchestrationService(
            LoanApplicationStore loanApplicationStore,
            CollectDisbursementFeePort feePort,
            DisbursementFee fee,
            DisbursementExecutionTransaction transaction,
            Clock clock) {
        this.loanApplicationStore = loanApplicationStore;
        this.feePort = feePort;
        this.fee = fee;
        this.transaction = transaction;
        this.clock = clock;
    }

    @Override
    public void execute(DisbursementTransaction ticket) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Fee collection must start outside a transaction");
        }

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
