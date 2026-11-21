package com.digitalbank.lending.saga.disbursement.application.service;

import com.digitalbank.lending.saga.disbursement.application.port.in.ClaimDisbursementTransactionCommand;
import com.digitalbank.lending.saga.disbursement.application.port.in.ClaimDisbursementTransactionUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementClaimRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementExecutionGuard;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementTransactionStorePort;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementFailureReason;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.disbursement.domain.StaleDisbursementTransactionException;
import com.digitalbank.lending.saga.loanapplication.api.ConcurrentLoanApplicationUpdateException;
import com.digitalbank.lending.saga.loanapplication.api.FailDisbursementCommand;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Owns the short database transactions of disbursement execution. It never calls the fee system.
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

        boolean applicationFailed = loanApplicationStore.failDisbursement(
                new FailDisbursementCommand(
                        application.loanApplicationId(), application.version(), now));
        if (!applicationFailed) {
            throw new ConcurrentLoanApplicationUpdateException();
        }
    }
}
