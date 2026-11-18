package com.digitalbank.lending.saga.underwriting.application.port.out;

import com.digitalbank.lending.saga.underwriting.domain.UnderwritingDecision;

/**
 * Evaluates loan approval rules in the Rule Engine. It is called only after AML, CIC and eKYC
 * succeed.
 */
public interface EvaluateUnderwritingRulePort {

    UnderwritingDecision evaluate(UnderwritingRuleFacts facts);
}