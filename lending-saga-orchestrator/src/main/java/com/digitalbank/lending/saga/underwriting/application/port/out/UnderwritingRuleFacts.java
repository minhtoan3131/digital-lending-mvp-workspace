package com.digitalbank.lending.saga.underwriting.application.port.out;

import com.digitalbank.lending.saga.underwriting.domain.AmlAssessment;
import com.digitalbank.lending.saga.underwriting.domain.CreditAssessment;
import com.digitalbank.lending.saga.underwriting.domain.IdentityAssessment;
import java.util.Set;

/**
 * Holds and validates the canonical loan facts sent to the Rule Engine.
 *
 * <p><b>Validation Rules:</b>
 * <ul>
 *   <li>Only supports product {@code CONSUMER_CASH_LOAN_V1} with currency {@code VND}.</li>
 *   <li>Requested amount must be between 10,000,000 and 100,000,000 VND.</li>
 *   <li>Loan term must be 6, 12, 18, 24, or 36 months.</li>
 *   <li>All prior checks must be successful ({@code AML = CLEAR}, {@code Credit = ACCEPTABLE}, {@code Identity = VERIFIED}).</li>
 * </ul>
 *
 * @param context Tracing and identity context for the underwriting process.
 * @param productCode Supported loan product code (must be {@code CONSUMER_CASH_LOAN_V1}).
 * @param requestedAmount Requested loan amount in VND (10M to 100M VND).
 * @param currency Loan currency (must be {@code VND}).
 * @param termMonths Loan duration in months (6, 12, 18, 24, or 36).
 * @param amlAssessment Result of the AML screening (must be {@code CLEAR}).
 * @param creditAssessment Result of the CIC credit assessment (must be {@code ACCEPTABLE}).
 * @param identityAssessment Result of the eKYC identity check (must be {@code VERIFIED}).
 */
public record UnderwritingRuleFacts(
        UnderwritingProviderContext context,
        String productCode,
        long requestedAmount,
        String currency,
        int termMonths,
        AmlAssessment amlAssessment,
        CreditAssessment creditAssessment,
        IdentityAssessment identityAssessment) {

    private static final long MIN_AMOUNT = 10_000_000L;
    private static final long MAX_AMOUNT = 100_000_000L;
    private static final Set<Integer> TERMS = Set.of(6, 12, 18, 24, 36);

    public UnderwritingRuleFacts {
        if (context == null) {
            throw new IllegalArgumentException("context must not be null");
        }
        if (!"CONSUMER_CASH_LOAN_V1".equals(productCode)) {
            throw new IllegalArgumentException("productCode is not supported");
        }
        if (requestedAmount < MIN_AMOUNT || requestedAmount > MAX_AMOUNT) {
            throw new IllegalArgumentException("requestedAmount is outside the allowed range");
        }
        if (!"VND".equals(currency)) {
            throw new IllegalArgumentException("currency must be VND");
        }
        if (!TERMS.contains(termMonths)) {
            throw new IllegalArgumentException("termMonths is not supported");
        }
        if (amlAssessment != AmlAssessment.CLEAR
                || creditAssessment != CreditAssessment.ACCEPTABLE
                || identityAssessment != IdentityAssessment.VERIFIED) {
            throw new IllegalArgumentException("Rule facts require successful prior checks");
        }
    }
}