package com.digitalbank.lending.saga.audit.api;

/**
 * Indicates that required security evidence could not be committed.
 *
 * <p>The public message is stable and contains no database or request detail.
 * The original cause is kept only for internal diagnostics and must not be
 * written to security outcome logs.</p>
 */
public final class SecurityAuditPersistenceException extends RuntimeException {

    private static final String MESSAGE =
            "The required security audit event could not be recorded.";

    /**
     * Creates the canonical failure while preserving the internal cause.
     *
     * @param cause original persistence or transaction failure
     */
    public SecurityAuditPersistenceException(Throwable cause) {
        super(MESSAGE, cause);
    }
}
