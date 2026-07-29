package com.digitalbank.lending.saga.loanapplication.internal;

import com.digitalbank.lending.saga.idempotency.api.IdempotencyPayloadConflictException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyProcessingStatus;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordData;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyReplayUnavailableException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRequestInProgressException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyResourceType;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationAcceptance;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationResult;
import org.springframework.stereotype.Component;

/**
 * Resolves an existing durable idempotency record for submit application.
 *
 * <p>Hash comparison happens before status handling. A reused key with a
 * different payload is always a conflict, even when the old request is still
 * PROCESSING.</p>
 */
@Component
final class SubmitApplicationIdempotencyResolver {

    private final SubmitApplicationSnapshotCodec snapshotCodec;

    SubmitApplicationIdempotencyResolver(
            SubmitApplicationSnapshotCodec snapshotCodec) {
        this.snapshotCodec = snapshotCodec;
    }

    /**
     * Resolves replay, in-progress, conflict, or unusable terminal state.
     *
     * @param record existing durable record
     * @param fingerprint fingerprint of the current canonical command
     * @return replayed stable acceptance for a valid COMPLETED record
     */
    SubmitApplicationResult resolve(
            IdempotencyRecordData record,
            RequestFingerprint fingerprint) {
        if (record == null) {
            throw new IllegalArgumentException("record must not be null");
        }
        if (fingerprint == null) {
            throw new IllegalArgumentException("fingerprint must not be null");
        }

        boolean sameFingerprint = record.fingerprintVersion() == fingerprint.version()
                && record.requestHash().equals(fingerprint.hash());
        if (!sameFingerprint) {
            throw new IdempotencyPayloadConflictException();
        }

        return switch (record.processingStatus()) {
            case PROCESSING -> throw new IdempotencyRequestInProgressException();
            case COMPLETED -> replayCompleted(record);
            case FAILED -> throw new IdempotencyReplayUnavailableException(
                    "FAILED idempotency replay is not supported by this snapshot contract"
            );
        };
    }

    private SubmitApplicationResult replayCompleted(IdempotencyRecordData record) {
        if (record.resourceType() != IdempotencyResourceType.LOAN_APPLICATION) {
            throw new IdempotencyReplayUnavailableException(
                    "Completed submit record has an invalid resource type"
            );
        }
        if (record.snapshotSchemaVersion() == null) {
            throw new IdempotencyReplayUnavailableException(
                    "Completed submit record has no snapshot schema version"
            );
        }

        SubmitApplicationAcceptance acceptance = snapshotCodec.decode(
                record.responseSnapshot(),
                record.snapshotSchemaVersion()
        );
        if (!acceptance.loanApplicationId().equals(record.resourceId())) {
            throw new IdempotencyReplayUnavailableException(
                    "Snapshot application ID does not match the durable resource"
            );
        }

        return new SubmitApplicationResult(acceptance, true);
    }
}

