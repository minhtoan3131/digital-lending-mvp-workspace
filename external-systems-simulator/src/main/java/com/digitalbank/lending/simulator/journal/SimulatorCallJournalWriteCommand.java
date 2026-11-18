package com.digitalbank.lending.simulator.journal;

import java.util.UUID;

/**
 * Command to record one logical provider call. {@code detail} must be short and sanitized:
 * no raw bodies, Authorization headers, JWTs, secrets, passwords, document binary or raw PII.
 */
public record SimulatorCallJournalWriteCommand(
        String callName,
        UUID correlationId,
        String operationId,
        String resultStatus,
        String detail
) {
}