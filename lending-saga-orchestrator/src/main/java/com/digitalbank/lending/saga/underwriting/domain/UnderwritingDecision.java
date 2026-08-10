package com.digitalbank.lending.saga.underwriting.domain;

/**
 * Represents the final canonical underwriting decision.
 *
 * <p>An approval always has an integer VND amount. Rejected and
 * manual-review decisions never carry an amount.</p>
 */
public record UnderwritingDecision(Type type, Long approvedAmount) {

    public UnderwritingDecision {
        if (type == null) {
            throw new IllegalArgumentException("type must not be null");
        }
        if (type == Type.APPROVE && approvedAmount == null) {
            throw new IllegalArgumentException("approvedAmount is required for approval");
        }
        if (type != Type.APPROVE && approvedAmount != null) {
            throw new IllegalArgumentException("approvedAmount is only allowed for approval");
        }
        if (approvedAmount != null && approvedAmount <= 0) {
            throw new IllegalArgumentException("approvedAmount must be positive");
        }
    }

    public static UnderwritingDecision approve(long approvedAmount) {
        return new UnderwritingDecision(Type.APPROVE, approvedAmount);
    }

    public static UnderwritingDecision reject() {
        return new UnderwritingDecision(Type.REJECT, null);
    }

    public static UnderwritingDecision manualReview() {
        return new UnderwritingDecision(Type.MANUAL_REVIEW, null);
    }

    public enum Type {
        APPROVE,
        REJECT,
        MANUAL_REVIEW
    }
}

