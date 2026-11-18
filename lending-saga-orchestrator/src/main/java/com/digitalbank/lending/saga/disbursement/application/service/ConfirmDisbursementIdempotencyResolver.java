package com.digitalbank.lending.saga.disbursement.application.service;

import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementResult;
import com.digitalbank.lending.saga.disbursement.application.port.in.DisbursementAcceptance;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyPayloadConflictException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyProcessingStatus;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordData;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyReplayUnavailableException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyResourceType;
import org.springframework.stereotype.Component;

/**
 * Decides what to do with an existing idempotency record.
 *
 * <p>The payload is compared before the status. A reused key with a different payload is always
 * a conflict. A record that is not COMPLETED cannot be seen from outside the transaction, so it
 * is an internal error, not "in progress".</p>
 */
@Component
final class ConfirmDisbursementIdempotencyResolver {

    private final DisbursementAcceptanceSnapshotCodec snapshotCodec;

    ConfirmDisbursementIdempotencyResolver(DisbursementAcceptanceSnapshotCodec snapshotCodec) {
        this.snapshotCodec = snapshotCodec;
    }

    /**
     * @throws IdempotencyPayloadConflictException when the key was used with another payload
     * @throws IdempotencyReplayUnavailableException when the record cannot be replayed
     */
    ConfirmDisbursementResult resolve(
            IdempotencyRecordData record,
            ConfirmDisbursementFingerprint fingerprint) {
        if (record.fingerprintVersion() != fingerprint.version()) {
            throw new IdempotencyReplayUnavailableException(
                    "The stored fingerprint version is not supported");
        }
        if (!record.requestHash().equals(fingerprint.hash())) {
            throw new IdempotencyPayloadConflictException();
        }
        if (record.processingStatus() != IdempotencyProcessingStatus.COMPLETED) {
            throw new IdempotencyReplayUnavailableException(
                    "The stored request is not completed");
        }
        if (record.resourceType() != IdempotencyResourceType.DISBURSEMENT_TRANSACTION) {
            throw new IdempotencyReplayUnavailableException(
                    "The stored request has an invalid resource type");
        }

        DisbursementAcceptance acceptance = snapshotCodec.fromRecord(record);
        return new ConfirmDisbursementResult(acceptance, true);
    }
}
