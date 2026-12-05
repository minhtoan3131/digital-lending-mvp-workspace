package com.digitalbank.lending.simulator.fee;

import java.util.UUID;

/** The validated request to refund a full fee in VND. */
public record FeeRefundCommand(
        UUID refundOperationId, UUID feeOperationId, UUID applicationReference, long amount) {
}
