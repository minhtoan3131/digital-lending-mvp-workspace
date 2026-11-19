package com.digitalbank.lending.bff.loanapplication.application;

import java.time.Instant;
import java.util.UUID;

/**
 * The checked application view from the load port. It has no ownership, accounts, documents,
 * persistence version, OTP or detailed contract data. It is not an HTTP DTO.
 *
 * <p>{@code approvedAmount} is {@code null} before approval or after rejection.
 * {@code disbursementTransactionId} is always {@code null}, also after the customer confirms
 * the disbursement. The customer follows the result with the application status. The ID is
 * returned only by the confirm disbursement response.</p>
 */
public record GetLoanApplicationResult(
        UUID loanApplicationId,
        String productCode,
        long requestedAmount,
        Long approvedAmount,
        String currency,
        int termMonths,
        String loanPurpose,
        ApplicationStatus applicationStatus,
        boolean contractSigned,
        Instant submittedAt,
        Instant updatedAt,
        UUID disbursementTransactionId) {

    /** Defines the canonical status vocabulary owned locally by the BFF. */
    public enum ApplicationStatus {
        PENDING_EVALUATION,
        MANUAL_REVIEW,
        APPROVED,
        DISBURSING,
        DISBURSED,
        DISBURSEMENT_FAILED,
        REJECTED;

        /** Returns whether this state must contain an approved amount. */
        public boolean requiresApprovedAmount() {
            return this != PENDING_EVALUATION && this != MANUAL_REVIEW && this != REJECTED;
        }
    }
}
