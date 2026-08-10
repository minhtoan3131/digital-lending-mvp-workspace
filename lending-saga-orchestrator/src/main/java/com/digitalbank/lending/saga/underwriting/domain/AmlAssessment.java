package com.digitalbank.lending.saga.underwriting.domain;

/**
 * Describes the canonical AML result used by underwriting decisions.
 */
public enum AmlAssessment {
    CLEAR,
    REJECT,
    UNCERTAIN
}

