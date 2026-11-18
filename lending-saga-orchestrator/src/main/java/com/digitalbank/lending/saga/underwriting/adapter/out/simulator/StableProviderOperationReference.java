package com.digitalbank.lending.saga.underwriting.adapter.out.simulator;

import java.util.UUID;

/**
 * Creates a stable operation reference {@code UW-{executionId}-{step}}. It stays the same across
 * retries or reclaims, so the provider can recognize the same logical operation.
 */
final class StableProviderOperationReference {

    private StableProviderOperationReference() {
    }

    static String forStep(UUID executionId, String step) {
        if (executionId == null) {
            throw new IllegalArgumentException("executionId must not be null");
        }
        if (!"AML".equals(step)
                && !"CIC".equals(step)
                && !"EKYC".equals(step)
                && !"RULE".equals(step)) {
            throw new IllegalArgumentException("step is not supported");
        }
        return "UW-" + executionId + "-" + step;
    }
}

