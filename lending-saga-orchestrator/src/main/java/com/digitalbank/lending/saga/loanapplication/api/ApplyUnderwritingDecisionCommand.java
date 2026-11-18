package com.digitalbank.lending.saga.loanapplication.api;

import java.time.Instant;
import java.util.UUID;

/**
 * A final underwriting decision to apply to a loan application.
 *
 * <p>The status must be APPROVED, REJECTED or MANUAL_REVIEW. APPROVED needs an approved amount
 * within the product limits. The other two must not have an amount.</p>
 */
public record ApplyUnderwritingDecisionCommand(
        UUID loanApplicationId,
        long expectedVersion,
        LoanApplicationStatus applicationStatus,
        Long approvedAmount,
        Instant decidedAt) {

    // Product bounds for approved credit amount (10,000,000 VND to 100,000,000 VND)
    private static final long MIN_AMOUNT = 10_000_000L;
    private static final long MAX_AMOUNT = 100_000_000L;

    public ApplyUnderwritingDecisionCommand {
        if (loanApplicationId == null) {
            throw new IllegalArgumentException("loanApplicationId must not be null");
        }
        if (expectedVersion < 0) {
            throw new IllegalArgumentException("expectedVersion must not be negative");
        }
        if (decidedAt == null) {
            throw new IllegalArgumentException("decidedAt must not be null");
        }

        boolean approved = applicationStatus == LoanApplicationStatus.APPROVED;
        boolean nonApproved = applicationStatus == LoanApplicationStatus.REJECTED
                || applicationStatus == LoanApplicationStatus.MANUAL_REVIEW;

        if (!approved && !nonApproved) {
            throw new IllegalArgumentException("Underwriting decision status is invalid");
        }

        if (approved && (approvedAmount == null
                || approvedAmount < MIN_AMOUNT
                || approvedAmount > MAX_AMOUNT)) {
            throw new IllegalArgumentException("APPROVED requires a valid approvedAmount");
        }

        if (nonApproved && approvedAmount != null) {
            throw new IllegalArgumentException(
                    "REJECTED or MANUAL_REVIEW must not have approvedAmount");
        }
    }
}