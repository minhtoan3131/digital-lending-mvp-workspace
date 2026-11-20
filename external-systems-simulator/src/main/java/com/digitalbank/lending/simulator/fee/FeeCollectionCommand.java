package com.digitalbank.lending.simulator.fee;

import java.util.UUID;

/**
 * A fee collection request that passed validation.
 */
record FeeCollectionCommand(
        UUID feeOperationId,
        UUID applicationReference,
        String debitAccountRef,
        long feeAmount,
        String currency
) {
}
