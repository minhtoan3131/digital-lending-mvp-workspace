package com.digitalbank.lending.saga.loanapplication.internal;

import com.digitalbank.lending.saga.idempotency.api.DuplicateLogicalIdempotencyRecordException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyOperationType;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordData;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyReplayUnavailableException;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationCommand;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationResult;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationUseCase;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Coordinates fingerprinting, durable idempotency decisions, and new submit work.
 *
 * <p>This bean intentionally has no transaction annotation. The new-command
 * transaction runs in {@link SubmitApplicationTransaction}. If a concurrent
 * insert loses, this service handles the exception only after that transaction
 * has rolled back, then reads the winning record in a fresh transaction.</p>
 */
@Component
final class SubmitApplicationService implements SubmitApplicationUseCase {

    private final IdempotencyRecordStore idempotencyRecordStore;
    private final SubmitApplicationFingerprint fingerprint;
    private final SubmitApplicationIdempotencyResolver resolver;
    private final SubmitApplicationTransaction transaction;

    SubmitApplicationService(
            IdempotencyRecordStore idempotencyRecordStore,
            SubmitApplicationFingerprint fingerprint,
            SubmitApplicationIdempotencyResolver resolver,
            SubmitApplicationTransaction transaction) {
        this.idempotencyRecordStore = idempotencyRecordStore;
        this.fingerprint = fingerprint;
        this.resolver = resolver;
        this.transaction = transaction;
    }

    @Override
    public SubmitApplicationResult submit(SubmitApplicationCommand command) {
        if (command == null) {
            throw new IllegalArgumentException("command must not be null");
        }

        RequestFingerprint requestFingerprint = fingerprint.create(command);
        LogicalIdempotencyKey logicalKey = new LogicalIdempotencyKey(
                command.customerSubject(),
                IdempotencyOperationType.SUBMIT_APPLICATION,
                command.idempotencyKey()
        );

        Optional<IdempotencyRecordData> existing = idempotencyRecordStore.find(
                logicalKey
        );
        if (existing.isPresent()) {
            return resolver.resolve(existing.get(), requestFingerprint);
        }

        try {
            return transaction.execute(command, logicalKey, requestFingerprint);
        } catch (DuplicateLogicalIdempotencyRecordException exception) {
            IdempotencyRecordData winner = idempotencyRecordStore.find(logicalKey)
                    .orElseThrow(() -> new IdempotencyReplayUnavailableException(
                            "The winning idempotency record could not be loaded",
                            exception
                    ));
            return resolver.resolve(winner, requestFingerprint);
        }
    }
}

