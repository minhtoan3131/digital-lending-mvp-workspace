package com.digitalbank.lending.saga.underwriting.domain;

/**
 * Lists the provider steps in their required execution order.
 */
public enum UnderwritingStep {
    AML,
    CIC,
    EKYC,
    RULE,
    COMPLETED
}

