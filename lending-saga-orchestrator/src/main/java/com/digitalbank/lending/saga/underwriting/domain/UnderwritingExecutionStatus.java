package com.digitalbank.lending.saga.underwriting.domain;

/**
 * Represents the technical execution status of an underwriting process in the Saga system.
 *
 * <p>This enum tracks the progress of background workers as they run underwriting steps
 * (such as AML, CIC, eKYC, and Rule Engine checks).</p>
 */
public enum UnderwritingExecutionStatus {

    /**
     * The execution is ready and waiting for a background worker to claim and run the next step.
     */
    READY,

    /**
     * A background worker is currently processing the current step and holding an active lease.
     */
    PROCESSING,

    /**
     * The underwriting execution has finished completely and produced a final business decision.
     */
    COMPLETED,

    /**
     * An internal technical or system error occurred (such as a database failure or token error),
     * so automatic processing has stopped.
     */
    OPERATIONAL_FAILED
}