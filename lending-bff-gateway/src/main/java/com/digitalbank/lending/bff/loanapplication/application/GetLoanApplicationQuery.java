package com.digitalbank.lending.bff.loanapplication.application;

import com.digitalbank.lending.bff.foundation.context.RequestContext;
import java.util.Objects;
import java.util.UUID;

/**
 * Requests one application for the verified customer in the request context.
 *
 * <p>Both IDs must be canonical UUID v4 values. This boundary does not accept
 * a raw customer token or customer headers supplied directly by the client.</p>
 */
public record GetLoanApplicationQuery(RequestContext requestContext, UUID loanApplicationId) {

    public GetLoanApplicationQuery {
        Objects.requireNonNull(requestContext, "requestContext must not be null");
        Objects.requireNonNull(loanApplicationId, "loanApplicationId must not be null");
        if (loanApplicationId.version() != 4 || loanApplicationId.variant() != 2) {
            throw new IllegalArgumentException("loanApplicationId must be UUID v4");
        }

        String correlationId = requestContext.correlationId();
        UUID parsed;
        try {
            parsed = UUID.fromString(correlationId);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("correlationId must be canonical UUID v4");
        }
        if (!parsed.toString().equals(correlationId)
                || parsed.version() != 4 || parsed.variant() != 2) {
            throw new IllegalArgumentException("correlationId must be canonical UUID v4");
        }
    }
}
