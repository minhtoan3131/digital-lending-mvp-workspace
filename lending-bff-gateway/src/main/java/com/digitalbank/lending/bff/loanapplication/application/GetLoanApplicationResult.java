package com.digitalbank.lending.bff.loanapplication.application;

import java.time.Instant;
import java.util.UUID;

/**
 * Contains the checked application view returned by the load port.
 *
 * <p>The view excludes ownership, accounts, documents, persistence version,
 * OTP, and detailed contract data. It is not an HTTP response DTO.</p>
 *
 * @param approvedAmount null before approval or after rejection
 * @param disbursementTransactionId always null in VS-06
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
