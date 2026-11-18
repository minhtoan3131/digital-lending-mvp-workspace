package com.digitalbank.lending.saga.disbursement.application.service;

import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementCommand;
import java.util.UUID;

/**
 * Stable commands for the confirmation tests. The values are synthetic.
 */
final class ConfirmDisbursementFixture {

    static final String CUSTOMER_SUBJECT = "customer-user-001";
    static final String CIF_CODE = "CIF000001";
    static final UUID CORRELATION_ID =
            UUID.fromString("44444444-4444-4444-8444-444444444444");
    static final UUID IDEMPOTENCY_KEY =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    static final long APPROVED_AMOUNT = 50_000_000L;

    private ConfirmDisbursementFixture() {
    }

    static ConfirmDisbursementCommand command(UUID applicationId) {
        return command(applicationId, IDEMPOTENCY_KEY, APPROVED_AMOUNT);
    }

    static ConfirmDisbursementCommand command(
            UUID applicationId,
            UUID idempotencyKey,
            long approvedAmount) {
        return commandFor(
                applicationId, CUSTOMER_SUBJECT, CIF_CODE, idempotencyKey, approvedAmount);
    }

    static ConfirmDisbursementCommand commandFor(
            UUID applicationId,
            String customerSubject,
            String cifCode,
            UUID idempotencyKey,
            long approvedAmount) {
        return new ConfirmDisbursementCommand(
                applicationId,
                customerSubject,
                cifCode,
                CORRELATION_ID,
                idempotencyKey,
                approvedAmount);
    }
}
