package com.digitalbank.lending.saga.underwriting.application.port.out;

import com.digitalbank.lending.saga.underwriting.domain.AmlAssessment;
import com.digitalbank.lending.saga.underwriting.domain.CreditAssessment;
import com.digitalbank.lending.saga.underwriting.domain.IdentityAssessment;
import java.util.Set;

/**
 * The canonical loan facts sent to the Rule Engine. The constructor checks:
 *
 * <ul>
 *   <li>product {@code CONSUMER_CASH_LOAN_V1} and currency {@code VND};</li>
 *   <li>requested amount from 10,000,000 to 100,000,000 VND;</li>
 *   <li>term of 6, 12, 18, 24 or 36 months;</li>
 *   <li>AML is {@code CLEAR}, credit is {@code ACCEPTABLE}, identity is {@code VERIFIED}.</li>
 * </ul>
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