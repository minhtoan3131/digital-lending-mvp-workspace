package com.digitalbank.lending.saga.underwriting.application.port.out;

/**
 * An internal technical failure in a provider call, such as a token, authentication, bad request
 * or configuration error. It marks the execution as an operational failure, not a credit decision.
 *
 * <p>The message is fixed and safe. Never copy raw provider bodies, tokens or secrets into it.</p>
 */
public final class UnderwritingProviderOperationalException extends RuntimeException {

    private final UnderwritingProviderErrorCode errorCode;

    /**
     * @throws IllegalArgumentException if {@code errorCode} is {@code null}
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

    public UnderwritingProviderErrorCode errorCode() {
        return errorCode;
    }
}