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
 * Runs the atomic new-command path for submit.
 *
 * <p>The idempotency record, application, documents, underwriting intent and snapshot commit in one
 * transaction. Any runtime failure rolls back all writes. It makes no provider call.</p>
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

