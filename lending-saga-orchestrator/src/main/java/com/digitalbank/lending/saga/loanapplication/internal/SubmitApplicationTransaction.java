package com.digitalbank.lending.saga.loanapplication.internal;

import com.digitalbank.lending.saga.idempotency.api.IdempotencyCompletion;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordData;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyResourceType;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.idempotency.api.NewIdempotencyRecord;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationAcceptance;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationCommand;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationResult;
import java.time.Clock;
import java.time.Instant;

import com.digitalbank.lending.saga.underwriting.application.port.out.UnderwritingExecutionStore;
import com.digitalbank.lending.saga.underwriting.application.service.UnderwritingExecutionIntentFactory;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Executes the atomic new-command path for submit application.
 *
 * <p>The idempotency record, loan application, document references,
 * underwriting intent, and stable snapshot commit in one PostgreSQL
 * transaction. Any runtime failure rolls back every write.</p>
 *
 * <p>This component performs no provider network call.</p>
 */
@Component
class SubmitApplicationTransaction {

    private final IdempotencyRecordStore idempotencyRecordStore;
    private final LoanApplicationStore loanApplicationStore;
    private final LoanApplicationFactory applicationFactory;
    private final SubmitApplicationSnapshotCodec snapshotCodec;
    private final Clock clock;
    private final UnderwritingExecutionStore underwritingExecutionStore;
    private final UnderwritingExecutionIntentFactory underwritingExecutionIntentFactory;

    SubmitApplicationTransaction(
            IdempotencyRecordStore idempotencyRecordStore,
            LoanApplicationStore loanApplicationStore,
            UnderwritingExecutionStore underwritingExecutionStore,
            UnderwritingExecutionIntentFactory underwritingExecutionIntentFactory,
            LoanApplicationFactory applicationFactory,
            SubmitApplicationSnapshotCodec snapshotCodec,
            Clock clock) {
        this.idempotencyRecordStore = idempotencyRecordStore;
        this.loanApplicationStore = loanApplicationStore;
        this.applicationFactory = applicationFactory;
        this.snapshotCodec = snapshotCodec;
        this.clock = clock;
        this.underwritingExecutionStore = underwritingExecutionStore;
        this.underwritingExecutionIntentFactory = underwritingExecutionIntentFactory;
    }

    /**
     * Persists one new logical request and completes its stable result.
     *
     * @param command canonical submit command
     * @param logicalKey trusted logical request identity
     * @param fingerprint canonical request fingerprint
     * @return non-replayed acceptance
     */
    @Transactional
    public SubmitApplicationResult execute(
            SubmitApplicationCommand command,
            LogicalIdempotencyKey logicalKey,
            RequestFingerprint fingerprint) {
        Instant now = clock.instant();

        IdempotencyRecordData processing = idempotencyRecordStore.insertProcessing(
                new NewIdempotencyRecord(
                        logicalKey,
                        fingerprint.hash(),
                        fingerprint.version(),
                        now,
                        null
                )
        );

        LoanApplicationData application = applicationFactory.create(command, now);
        LoanApplicationData storedApplication = loanApplicationStore.insert(application);

        UnderwritingExecution execution = underwritingExecutionIntentFactory.create(
                storedApplication.loanApplicationId(),
                now);
        underwritingExecutionStore.insert(execution);

        SubmitApplicationAcceptance acceptance = new SubmitApplicationAcceptance(
                storedApplication.loanApplicationId(),
                storedApplication.applicationStatus(),
                storedApplication.submittedAt()
        );
        EncodedSubmitApplicationSnapshot snapshot = snapshotCodec.encode(acceptance);

        idempotencyRecordStore.complete(
                processing.idempotencyRecordId(),
                new IdempotencyCompletion(
                        IdempotencyResourceType.LOAN_APPLICATION,
                        storedApplication.loanApplicationId(),
                        snapshot.json(),
                        snapshot.schemaVersion()
                ),
                now
        );

        return new SubmitApplicationResult(acceptance, false);
    }
}

