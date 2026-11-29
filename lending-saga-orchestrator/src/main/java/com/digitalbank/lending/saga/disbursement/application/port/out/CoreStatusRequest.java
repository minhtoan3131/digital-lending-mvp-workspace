package com.digitalbank.lending.saga.disbursement.application.port.out;

import java.util.UUID;

/**
 * A question about one transfer. {@code coreTraceNo} is the transfer ID saved on the
 * disbursement transaction.
 */
public record CoreStatusRequest(UUID coreTraceNo, UUID correlationId) {

    public CoreStatusRequest {
        if (coreTraceNo == null) {
            throw new IllegalArgumentException("coreTraceNo must not be null");
        }
        if (correlationId == null) {
            throw new IllegalArgumentException("correlationId must not be null");
        }
    }
}
