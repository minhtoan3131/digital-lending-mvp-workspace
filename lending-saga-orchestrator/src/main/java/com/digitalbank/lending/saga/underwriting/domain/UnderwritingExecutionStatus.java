package com.digitalbank.lending.saga.underwriting.domain;

/**
 * Technical status of an underwriting execution.
 */
public enum UnderwritingExecutionStatus {

    READY,

    PROCESSING,

    COMPLETED,

    /**
     * A technical error stopped automatic processing.
     */
    OPERATIONAL_FAILED
}