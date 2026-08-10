package com.digitalbank.lending.saga.underwriting.application.port.out;

import com.digitalbank.lending.saga.underwriting.domain.UnderwritingDecision;

/**
 * Output port for evaluating loan approval rules via the Rule Engine.
 *
 * <p>Called only after all prior checks (AML, CIC, and eKYC) have succeeded
 * to determine the final credit decision and approved amount.</p>
 */
public interface EvaluateUnderwritingRulePort {

    /**
     * Evaluates the final underwriting decision using validated loan facts.
     *
     * @param facts Verified loan details and successful results from prior checks.
     * @return The final decision ({@code APPROVE} with approved amount, {@code REJECT}, or {@code MANUAL_REVIEW}).
     */
    UnderwritingDecision evaluate(UnderwritingRuleFacts facts);
}