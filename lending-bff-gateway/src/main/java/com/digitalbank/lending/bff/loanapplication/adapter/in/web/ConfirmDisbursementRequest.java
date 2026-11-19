package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * The public body to confirm a disbursement. It has one field only.
 *
 * <p>The amount is the amount the customer saw, in VND. Saga only compares it with the approved
 * amount. The dedicated JSON reader accepts only a whole number in the {@code long} range.</p>
 */
@JsonDeserialize(using = ConfirmDisbursementRequestDeserializer.class)
public record ConfirmDisbursementRequest(
        @NotNull(message = "approvedAmount is required")
        @Positive(message = "approvedAmount must be above zero")
        Long approvedAmount) {

    /** Hides the amount from logs. */
    @Override
    public String toString() {
        return "ConfirmDisbursementRequest[approvedAmount=REDACTED]";
    }
}
