package com.digitalbank.lending.saga.disbursement.adapter.in.web;

import jakarta.validation.constraints.NotNull;

/**
 * The only JSON field accepted from the BFF.
 *
 * <p>The amount is what the customer saw. The Saga compares it with the approved amount. It is
 * never paid out. {@code toString()} hides it.</p>
 */
record InternalConfirmDisbursementRequest(@NotNull Long approvedAmount) {

    @Override
    public String toString() {
        return "InternalConfirmDisbursementRequest[approvedAmount=REDACTED]";
    }
}
