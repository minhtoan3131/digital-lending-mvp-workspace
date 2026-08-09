package com.digitalbank.lending.saga.loanapplication.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Represents a command to apply a final underwriting decision to a loan application.
 *
 * <p>Uses optimistic locking to prevent concurrent updates and enforces key business rules:
 * <ul>
 *   <li>The application status must strictly be APPROVED, REJECTED, or MANUAL_REVIEW.</li>
 *   <li>An APPROVED status requires an approved amount within product limits (10,000,000 VND to 100,000,000 VND).</li>
 *   <li>A REJECTED or MANUAL_REVIEW status must not include an approved amount.</li>
 * </ul>
 * </p>
 *
 * @param loanApplicationId the unique ID of the target loan application (cannot be null)
 * @param expectedVersion   the expected database version for optimistic locking (must not be negative)
 * @param applicationStatus the terminal decision status (must be APPROVED, REJECTED, or MANUAL_REVIEW)
 * @param approvedAmount    the backend-approved credit amount in VND (required for APPROVED; must be null for REJECTED or MANUAL_REVIEW)
 * @param decidedAt         the timestamp when the underwriting decision was made (cannot be null)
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

        // Underwriting decision status must strictly be APPROVED, REJECTED, or MANUAL_REVIEW
        if (!approved && !nonApproved) {
            throw new IllegalArgumentException("Underwriting decision status is invalid");
        }

        // Rule 1: APPROVED status strictly requires a non-null amount within legal product limits
        if (approved && (approvedAmount == null
                || approvedAmount < MIN_AMOUNT
                || approvedAmount > MAX_AMOUNT)) {
            throw new IllegalArgumentException("APPROVED requires a valid approvedAmount");
        }

        // Rule 2: REJECTED or MANUAL_REVIEW status MUST NOT contain an approved amount
        if (nonApproved && approvedAmount != null) {
            throw new IllegalArgumentException(
                    "REJECTED or MANUAL_REVIEW must not have approvedAmount");
        }
    }
}