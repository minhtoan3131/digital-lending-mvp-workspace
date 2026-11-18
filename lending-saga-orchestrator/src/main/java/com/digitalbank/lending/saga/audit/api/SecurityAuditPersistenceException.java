package com.digitalbank.lending.saga.audit.api;

/**
 * Required security evidence could not be committed.
 *
 * <p>The message is stable and has no database or request detail. The cause is for internal
 * diagnostics only. Do not write it to security logs.</p>
 */
public final class SecurityAuditPersistenceException extends RuntimeException {

    private static final String MESSAGE =
            "The required security audit event could not be recorded.";

    public SecurityAuditPersistenceException(Throwable cause) {
        super(MESSAGE, cause);
    }
}
