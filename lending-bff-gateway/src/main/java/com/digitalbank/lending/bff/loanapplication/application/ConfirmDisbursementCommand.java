package com.digitalbank.lending.bff.loanapplication.application;

import com.digitalbank.lending.bff.foundation.context.RequestContext;
import java.util.Objects;
import java.util.UUID;

/**
 * Confirms the disbursement of one application for a verified customer.
 *
 * <p>The amount is only for Saga to compare. Saga always disburses the approved amount.</p>
 *
 * @param idempotencyKey the key made by the app for this one tap, a UUID v4
 * @param approvedAmount the amount the customer saw, in VND, above zero
 */
public record ConfirmDisbursementCommand(
        RequestContext requestContext,
        UUID loanApplicationId,
        UUID idempotencyKey,
        long approvedAmount) {

    public ConfirmDisbursementCommand {
        // Reuse the ID and correlation ID rules. This makes no network call.
        new GetLoanApplicationQuery(requestContext, loanApplicationId);
        Objects.requireNonNull(idempotencyKey, "idempotencyKey must not be null");
        if (idempotencyKey.version() != 4 || idempotencyKey.variant() != 2) {
            throw new IllegalArgumentException("idempotencyKey must be UUID v4");
        }
        if (approvedAmount <= 0) {
            throw new IllegalArgumentException("approvedAmount must be above zero");
        }
    }

    /** Hides the customer identity, the key and the amount. */
    @Override
    public String toString() {
        return "ConfirmDisbursementCommand[loanApplicationId=" + loanApplicationId + "]";
    }
}
