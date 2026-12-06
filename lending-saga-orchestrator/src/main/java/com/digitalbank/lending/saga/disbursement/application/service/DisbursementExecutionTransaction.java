package com.digitalbank.lending.saga.disbursement.application.service;

import com.digitalbank.lending.saga.disbursement.application.port.in.ClaimDisbursementTransactionCommand;
import com.digitalbank.lending.saga.disbursement.application.port.in.ClaimDisbursementTransactionUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementClaimRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementExecutionGuard;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementTransactionStorePort;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementFailureReason;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.disbursement.domain.OperatorReviewReason;
import com.digitalbank.lending.saga.disbursement.domain.StaleDisbursementTransactionException;
import com.digitalbank.lending.saga.loanapplication.api.CompleteDisbursementCommand;
import com.digitalbank.lending.saga.loanapplication.api.ConcurrentLoanApplicationUpdateException;
import com.digitalbank.lending.saga.loanapplication.api.FailDisbursementCommand;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Owns the short database transactions of disbursement execution. It never calls another system.
 *
 * <p>Call it through the Spring bean, so each transaction starts. A save that finds the worker
 * has lost the claim throws, and the transaction rolls back.</p>
 */
@Component
class DisbursementExecutionTransaction implements ClaimDisbursementTransactionUseCase {

    private final DisbursementTransactionStorePort ticketStore;
    private final LoanApplicationStore loanApplicationStore;

    DisbursementExecutionTransaction(
            DisbursementTransactionStorePort ticketStore,
            LoanApplicationStore loanApplicationStore) {
        this.ticketStore = ticketStore;
        this.loanApplicationStore = loanApplicationStore;
    }

    @Override
    @Transactional
    public Optional<DisbursementTransaction> claimNext(
            ClaimDisbursementTransactionCommand command) {
        return ticketStore.claimNext(new DisbursementClaimRequest(
                command.leaseOwner(), command.claimedAt(), command.leaseDuration()));
    }

    /**
     * @throws StaleDisbursementTransactionException when the worker no longer holds the ticket
     */
    @Transactional
    public void recordFeeCollected(
            DisbursementTransaction ticket,
            String feeTransactionRef,
            Instant now) {
        boolean saved = ticketStore.recordFeeCollected(
                DisbursementExecutionGuard.from(ticket), feeTransactionRef, now);
        if (!saved) {
            throw new StaleDisbursementTransactionException();
        }
    }

    /**
     * Fails the ticket first, then the application. If either update changes no row, the
     * exception rolls back both.
     *
     * @param application the application as the caller read it before the fee call
     * @throws StaleDisbursementTransactionException when the worker no longer holds the ticket
     * @throws ConcurrentLoanApplicationUpdateException when the application changed after it was
     * read
     */
    @Transactional
    public void recordFeeDeclined(
            DisbursementTransaction ticket,
            LoanApplicationData application,
            Instant now) {
        boolean ticketFailed = ticketStore.recordFeeDeclined(
                DisbursementExecutionGuard.from(ticket),
                DisbursementFailureReason.FEE_COLLECTION_DEFINITIVE_FAILURE,
                now);
        if (!ticketFailed) {
            throw new StaleDisbursementTransactionException();
        }

        failApplication(application, now);
    }

    /**
     * Starts the refund and keeps the application in DISBURSING.
     *
     * @throws StaleDisbursementTransactionException when the worker no longer holds the ticket
     */
    @Transactional
    public void recordCoreRejected(
            DisbursementTransaction ticket, String rejectionCode, Instant now) {
        boolean saved = ticketStore.recordCoreRejected(
                DisbursementExecutionGuard.from(ticket), rejectionCode, now);
        if (!saved) {
            throw new StaleDisbursementTransactionException();
        }
    }

    /**
     * Fails the ticket and application together after the fee was refunded. If the application
     * save fails, the ticket remains in FEE_REFUNDING and keeps its refund operation ID.
     *
     * @param application the application as the caller read it before the refund call
     * @throws StaleDisbursementTransactionException when the worker no longer holds the ticket
     * @throws ConcurrentLoanApplicationUpdateException when the application changed after it was
     * read
     */
    @Transactional
    public void recordFeeRefunded(
            DisbursementTransaction ticket,
            String feeRefundRef,
            LoanApplicationData application,
            Instant now) {
        if (!ticket.loanApplicationId().equals(application.loanApplicationId())) {
            throw new IllegalArgumentException("The application must match the refund ticket");
        }
        boolean saved = ticketStore.recordFeeRefunded(
                DisbursementExecutionGuard.from(ticket), feeRefundRef, now);
        if (!saved) {
            throw new StaleDisbursementTransactionException();
        }
        failApplication(application, now);
    }

    /**
     * Stops automatic work and leaves the ticket for an operator. The status, the saved references
     * and the application do not change.
     *
     * @throws StaleDisbursementTransactionException when the worker no longer holds the ticket
     */
    @Transactional
    public void recordOperatorReview(
            DisbursementTransaction ticket, OperatorReviewReason reason, Instant now) {
        boolean saved = ticketStore.recordOperatorReview(
                DisbursementExecutionGuard.from(ticket), reason, now);
        if (!saved) {
            throw new StaleDisbursementTransactionException();
        }
    }

    private void failApplication(LoanApplicationData application, Instant now) {
        boolean applicationFailed = loanApplicationStore.failDisbursement(
                new FailDisbursementCommand(
                        application.loanApplicationId(), application.version(), now));
        if (!applicationFailed) {
            throw new ConcurrentLoanApplicationUpdateException();
        }
    }

    /**
     * Creates the core transfer ID and saves it with the status CORE_DISBURSING. The save is
     * committed when this method returns, so the caller may send the order after it.
     *
     * @return the transaction as saved. Use it for every later save.
     * @throws StaleDisbursementTransactionException when the worker no longer holds the ticket
     */
    @Transactional
    public DisbursementTransaction recordCoreDispatching(
            DisbursementTransaction ticket,
            Instant now) {
        return ticketStore.recordCoreDispatching(
                        DisbursementExecutionGuard.from(ticket), UUID.randomUUID(), now)
                .orElseThrow(StaleDisbursementTransactionException::new);
    }

    /**
     * Completes the ticket first, then the application. If either update changes no row, the
     * exception rolls back both.
     *
     * @param ticket a ticket with a started core transfer: the one that
     * {@link #recordCoreDispatching} returned, or one claimed for a status check
     * @param application the application as the caller read it before the core call
     * @throws StaleDisbursementTransactionException when the worker no longer holds the ticket
     * @throws ConcurrentLoanApplicationUpdateException when the application changed after it was
     * read
     */
    @Transactional
    public void recordCoreBooked(
            DisbursementTransaction ticket,
            String coreReferenceNo,
            LoanApplicationData application,
            Instant now) {
        boolean ticketCompleted = ticketStore.recordCoreBooked(
                DisbursementExecutionGuard.from(ticket), coreReferenceNo, now);
        if (!ticketCompleted) {
            throw new StaleDisbursementTransactionException();
        }

        boolean applicationCompleted = loanApplicationStore.completeDisbursement(
                new CompleteDisbursementCommand(
                        application.loanApplicationId(), application.version(), now));
        if (!applicationCompleted) {
            throw new ConcurrentLoanApplicationUpdateException();
        }
    }

    /**
     * Saves that the core result is unknown and when to check it again. The application does not
     * change.
     *
     * @param ticket a ticket with a started core transfer: the one that
     * {@link #recordCoreDispatching} returned, or one claimed for a status check
     * @throws StaleDisbursementTransactionException when the worker no longer holds the ticket
     */
    @Transactional
    public void recordCoreOutcomeUnknown(
            DisbursementTransaction ticket,
            Instant nextAttemptAt,
            Instant now) {
        boolean saved = ticketStore.recordCoreOutcomeUnknown(
                DisbursementExecutionGuard.from(ticket), nextAttemptAt, now);
        if (!saved) {
            throw new StaleDisbursementTransactionException();
        }
    }
}
