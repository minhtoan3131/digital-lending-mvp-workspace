package com.digitalbank.lending.simulator.rule;

import com.digitalbank.lending.simulator.rule.v1.AmlOutcome;
import com.digitalbank.lending.simulator.rule.v1.CreditOutcome;
import com.digitalbank.lending.simulator.rule.v1.EvaluateDecisionRequest;
import com.digitalbank.lending.simulator.rule.v1.IdentityOutcome;
import java.util.Set;

/**
 * Protects the exact semantic input accepted by the MVP Rule Engine.
 */
final class RuleEvaluationRequestValidator {

    private static final long MIN_AMOUNT = 10_000_000L;
    private static final long MAX_AMOUNT = 100_000_000L;
    private static final Set<Integer> SUPPORTED_TERMS = Set.of(6, 12, 18, 24, 36);
    private static final String UUID_TEXT =
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    private RuleEvaluationRequestValidator() {
    }

    static void validate(EvaluateDecisionRequest request) {
        boolean invalid = request == null
                || !request.getUnknownFields().asMap().isEmpty()
                || !request.getEvaluationRequestId().matches("^UW-" + UUID_TEXT + "-RULE$")
                || !request.getApplicationReference().matches("^" + UUID_TEXT + "$")
                || !"CONSUMER_CASH_LOAN_V1".equals(request.getProductCode())
                || !request.hasRequestedAmount()
                || !request.getRequestedAmount().getUnknownFields().asMap().isEmpty()
                || request.getRequestedAmount().getAmount() < MIN_AMOUNT
                || request.getRequestedAmount().getAmount() > MAX_AMOUNT
                || !"VND".equals(request.getRequestedAmount().getCurrency())
                || !SUPPORTED_TERMS.contains(request.getTermMonths())
                || request.getAmlOutcome() != AmlOutcome.AML_OUTCOME_CLEAR
                || request.getCreditOutcome() != CreditOutcome.CREDIT_OUTCOME_ACCEPTABLE
                || request.getIdentityOutcome() != IdentityOutcome.IDENTITY_OUTCOME_VERIFIED;

        if (invalid) {
            throw new RuleProviderRequestException();
        }
    }
}

