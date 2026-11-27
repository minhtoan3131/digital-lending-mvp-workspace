package com.digitalbank.lending.saga.disbursement.application.port.out;

import java.util.UUID;

/**
 * The transfer order for the core system. All four values are required.
 *
 * <p>{@code coreTraceNo} is the transfer ID saved on the disbursement transaction. The core
 * system books only one transfer for each ID.</p>
 */
public record CoreDisbursementRequest(
        UUID coreTraceNo,
        String settlementAccountId,
        long approvedAmount,
        UUID correlationId) {

    private static final int SETTLEMENT_ACCOUNT_ID_MAX_LENGTH = 64;

    public CoreDisbursementRequest {
        if (coreTraceNo == null) {
            throw new IllegalArgumentException("coreTraceNo must not be null");
        }
        if (settlementAccountId == null
                || settlementAccountId.isBlank()
                || settlementAccountId.length() > SETTLEMENT_ACCOUNT_ID_MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "settlementAccountId must not be blank and must have at most 64 characters");
        }
        if (approvedAmount <= 0) {
            throw new IllegalArgumentException("approvedAmount must be positive");
        }
        if (correlationId == null) {
            throw new IllegalArgumentException("correlationId must not be null");
        }
    }

    /**
     * Leaves out the account and the amount, so a log line cannot show them.
     */
    @Override
    public String toString() {
        return "CoreDisbursementRequest[coreTraceNo=" + coreTraceNo
                + ", correlationId=" + correlationId + "]";
    }
}
