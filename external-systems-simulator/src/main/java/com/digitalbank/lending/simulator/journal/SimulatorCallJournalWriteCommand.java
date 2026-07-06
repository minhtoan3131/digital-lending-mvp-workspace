package com.digitalbank.lending.simulator.journal;

import java.util.UUID;

/**
 * Command for writing a Simulator call journal entry.
 *
 * <p>This record contains the minimal information needed to record that the
 * Simulator received or handled one logical provider call.
 *
 * <p>The command is intended for provider implementations that will be added
 * later. A provider can create this command and pass it to the journal writer
 * after handling a logical call.
 *
 * <p>The {@code detail} value must be short and sanitized. It must not contain
 * raw request bodies, raw response bodies, Authorization headers, JWTs, client
 * secrets, passwords, document binary, provider raw payloads, or raw PII.
 *
 * @param callName the logical provider call name, such as {@code CRM_GET} or {@code CORE_POST}
 * @param correlationId the correlation ID for tracing the call, when available
 * @param operationId the provider operation ID, when available
 * @param resultStatus the logical result status of the call
 * @param detail a short sanitized technical detail, when available
 */
public record SimulatorCallJournalWriteCommand(
        String callName,
        UUID correlationId,
        String operationId,
        String resultStatus,
        String detail
) {
}