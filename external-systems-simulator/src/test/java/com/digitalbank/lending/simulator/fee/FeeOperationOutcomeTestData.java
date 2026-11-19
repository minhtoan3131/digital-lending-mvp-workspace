package com.digitalbank.lending.simulator.fee;

import java.time.Instant;
import java.util.UUID;

public final class FeeOperationOutcomeTestData {

    public static final Instant RECORDED_AT = Instant.parse("2026-11-19T00:00:00Z");
    public static final String TRANSACTION_REFERENCE = "33333333-3333-4333-8333-333333333333";

    private static final UUID APPLICATION_REFERENCE =
            UUID.fromString("22222222-2222-4222-8222-222222222222");

    private FeeOperationOutcomeTestData() {
    }

    public static FeeOperationOutcome collected(UUID feeOperationId) {
        return new FeeOperationOutcome(
                feeOperationId,
                APPLICATION_REFERENCE,
                FeeOperationOutcome.Outcome.COLLECTED,
                TRANSACTION_REFERENCE,
                100_000,
                "VND",
                RECORDED_AT
        );
    }

    public static FeeOperationOutcome declined(UUID feeOperationId) {
        return new FeeOperationOutcome(
                feeOperationId,
                APPLICATION_REFERENCE,
                FeeOperationOutcome.Outcome.DECLINED,
                null,
                100_000,
                "VND",
                RECORDED_AT
        );
    }
}
