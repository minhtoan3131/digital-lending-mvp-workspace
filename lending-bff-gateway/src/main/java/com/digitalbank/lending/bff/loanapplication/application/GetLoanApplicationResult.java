package com.digitalbank.lending.bff.loanapplication.application;

import java.time.Instant;
import java.util.UUID;

/**
 * The checked application view from the load port. It has no ownership, accounts, documents,
 * persistence version, OTP or detailed contract data. It is not an HTTP DTO.
 *
 * <p>{@code approvedAmount} is {@code null} before approval or after rejection.
 * {@code disbursementTransactionId} is {@code null} until the customer confirms the
 * disbursement. From then on it holds the same ID that the confirm disbursement response
 * returned, in {@code DISBURSING}, {@code DISBURSED} and {@code DISBURSEMENT_FAILED}.</p>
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

        /** Returns whether this state must contain a disbursement transaction ID. */
        public boolean hasDisbursementTransaction() {
            return this == DISBURSING || this == DISBURSED || this == DISBURSEMENT_FAILED;
        }
    }
}
