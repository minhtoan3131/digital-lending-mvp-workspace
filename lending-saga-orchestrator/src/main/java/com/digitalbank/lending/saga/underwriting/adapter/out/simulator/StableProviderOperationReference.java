package com.digitalbank.lending.saga.underwriting.adapter.out.simulator;

import java.util.UUID;

/**
 * Utility class to generate a stable, deterministic operation reference for provider calls.
 * <p>
 * The reference format (UW-{executionId}-{step}) remains consistent across task retries or reclaims,
 * allowing the downstream provider to recognize identical logical operations.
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

