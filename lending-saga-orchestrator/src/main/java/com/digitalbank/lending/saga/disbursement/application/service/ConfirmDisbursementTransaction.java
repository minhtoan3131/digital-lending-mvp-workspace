package com.digitalbank.lending.saga.disbursement.application.service;

import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementResult;
import com.digitalbank.lending.saga.disbursement.application.port.in.DisbursementAcceptance;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementTransactionStorePort;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordData;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.idempotency.api.NewIdempotencyRecord;
import com.digitalbank.lending.saga.loanapplication.api.ConcurrentLoanApplicationUpdateException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.StartDisbursementCommand;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves the four parts of an accepted confirmation in one transaction: the idempotency record,
 * the disbursement ticket, the application state and the replay snapshot.
 *
 * <p>Any runtime failure rolls back all four. The class makes no call to the fee system or Core.
 * Call it through the Spring bean, so the transaction starts.</p>
 */
@Component
class ConfirmDisbursementTransaction {

    private final IdempotencyRecordStore idempotencyRecordStore;
    private final DisbursementTransactionStorePort disbursementTransactionStore;
    private final LoanApplicationStore loanApplicationStore;
    private final DisbursementAcceptanceSnapshotCodec snapshotCodec;

    ConfirmDisbursementTransaction(
            IdempotencyRecordStore idempotencyRecordStore,
            DisbursementTransactionStorePort disbursementTransactionStore,
            LoanApplicationStore loanApplicationStore,
            DisbursementAcceptanceSnapshotCodec snapshotCodec) {
        this.idempotencyRecordStore = idempotencyRecordStore;
        this.disbursementTransactionStore = disbursementTransactionStore;
        this.loanApplicationStore = loanApplicationStore;
        this.snapshotCodec = snapshotCodec;
    }

    /**
     * Saves the request. The idempotency record goes first, so two requests with the same key
     * always meet at that record.
     *
     * @param expectedVersion the application version read before the rules were checked
     * @throws ConcurrentLoanApplicationUpdateException when the application changed since it was read
     */
    @Transactional
    public ConfirmDisbursementResult execute(
            LogicalIdempotencyKey logicalKey,
            ConfirmDisbursementFingerprint fingerprint,
            long expectedVersion,
            DisbursementTransaction ticket,
            Instant acceptedAt) {
        IdempotencyRecordData processing = idempotencyRecordStore.insertProcessing(
                new NewIdempotencyRecord(
                        logicalKey, fingerprint.hash(), fingerprint.version(), acceptedAt, null));

        disbursementTransactionStore.insert(ticket);

        boolean started = loanApplicationStore.startDisbursement(new StartDisbursementCommand(
                ticket.loanApplicationId(), expectedVersion, acceptedAt));
        if (!started) {
            throw new ConcurrentLoanApplicationUpdateException();
        }

        DisbursementAcceptance acceptance = new DisbursementAcceptance(
                ticket.loanApplicationId(),
                ticket.disbursementTransactionId(),
                LoanApplicationStatus.DISBURSING,
                acceptedAt);
        idempotencyRecordStore.complete(
                processing.idempotencyRecordId(),
                snapshotCodec.toCompletion(acceptance),
                acceptedAt);

        return new ConfirmDisbursementResult(acceptance, false);
    }
}
