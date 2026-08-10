package com.digitalbank.lending.saga.underwriting.application.port.out;

/**
 * Signals an internal technical failure during an underwriting provider integration call.
 *
 * <p><b>Operational Guardrail:</b> This exception represents system-level issues (such as
 * token acquisition failures, authentication errors, bad requests, or local configuration errors).
 * It marks the execution as an operational failure rather than fabricating a customer credit decision
 * (such as {@code REJECTED} or {@code MANUAL_REVIEW}).</p>
 *
 * <p><b>Security Protection:</b> The error message is fixed and safe. Raw provider response
 * bodies, tokens, secrets, or credentials must never be copied into this exception to prevent
 * sensitive data leaks in logs.</p>
 */
public final class UnderwritingProviderOperationalException extends RuntimeException {

    private final UnderwritingProviderErrorCode errorCode;

    /**
     * Constructs a new operational exception with a safe error code and an underlying cause.
     *
     * @param errorCode The categorized operational error code (must not be {@code null}).
     * @param cause The underlying cause of the integration failure.
     * @throws IllegalArgumentException if {@code errorCode} is {@code null}.
     */
    public UnderwritingProviderOperationalException(
            UnderwritingProviderErrorCode errorCode,
            Throwable cause) {
        super("Underwriting provider operation could not be completed", cause);
        if (errorCode == null) {
            throw new IllegalArgumentException("errorCode must not be null");
        }
        this.errorCode = errorCode;
    }

    /**
     * Returns the safe operational error code associated with this failure.
     *
     * @return The {@link UnderwritingProviderErrorCode} representing the failure type.
     */
    public UnderwritingProviderErrorCode errorCode() {
        return errorCode;
    }
}