package com.digitalbank.lending.simulator.journal;

import java.time.Instant;
import java.util.UUID;

/**
 * Read model of one logged provider call. It is technical evidence for call-count checks,
 * for example how many times {@code CRM_GET} or {@code CORE_POST} was called.
 *
 * <p>It holds sanitized data only: no raw bodies, Authorization headers, JWTs, secrets,
 * passwords, document binary or raw PII.</p>
 */
public record SimulatorCallJournalEntry(
        UUID id,
        String callName,
        UUID correlationId,
        String operationId,
        String resultStatus,
        String detail,
        Instant recordedAt
) {
}