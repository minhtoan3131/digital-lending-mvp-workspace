package com.digitalbank.lending.simulator.journal;

import java.time.Instant;
import java.util.UUID;

/**
 * Read model for one Simulator call journal entry.
 *
 * <p>This record represents one logical provider call that was recorded by the
 * Simulator. It is returned when listing journal entries from the admin command
 * or from tests.
 *
 * <p>The entry is used as technical evidence for call count verification. For
 * example, later scenarios can check how many times {@code CRM_GET},
 * {@code FEE_COLLECT}, or {@code CORE_POST} was recorded.
 *
 * <p>This record should only contain sanitized journal data. It must not expose
 * raw request bodies, raw response bodies, Authorization headers, JWTs, client
 * secrets, passwords, document binary, provider raw payloads, or raw PII.
 *
 * @param id the unique journal entry ID
 * @param callName the logical provider call name, such as {@code CRM_GET} or {@code CORE_POST}
 * @param correlationId the correlation ID linked to the call, when available
 * @param operationId the provider operation ID, when available
 * @param resultStatus the logical result status of the call
 * @param detail a short sanitized technical detail, when available
 * @param recordedAt the time when the journal entry was recorded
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