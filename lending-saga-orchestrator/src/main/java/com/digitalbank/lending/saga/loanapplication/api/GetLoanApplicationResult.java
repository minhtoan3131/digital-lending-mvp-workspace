package com.digitalbank.lending.saga.loanapplication.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Provides the public-safe view of one owned loan application.
 *
 * <p>The result intentionally excludes customer identity, account details,
 * documents, persistence version, contract details, and underwriting data.</p>
 *
 * @param disbursementTransactionId always {@code null} in VS-06 because no
 *                                  disbursement transaction exists yet
 */
public record GetLoanApplicationResult(
        UUID loanApplicationId,
        String productCode,
        long requestedAmount,
        Long approvedAmount,
        String currency,
        int termMonths,
        String loanPurpose,
        LoanApplicationStatus applicationStatus,
        boolean contractSigned,
        Instant submittedAt,
        Instant updatedAt,
        UUID disbursementTransactionId
) {
}
