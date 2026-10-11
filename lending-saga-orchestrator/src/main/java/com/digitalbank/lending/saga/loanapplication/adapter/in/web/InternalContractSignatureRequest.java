package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Carries the two allowed fields for an internal contract signing request.
 *
 * <p>Customer identity comes from trusted headers, not from this body.
 * The OTP is used only during the request and must not be logged or stored.
 * The custom string representation hides all input values.</p>
 */
record InternalContractSignatureRequest(
        @NotBlank(message = "contractVersion must not be blank")
        @Size(max = 16, message = "contractVersion must not exceed 16 characters")
        @Pattern(regexp = "^[0-9]+\\.[0-9]+$", message = "contractVersion has an invalid format")
        @JsonDeserialize(using = InternalContractStringDeserializer.class)
        String contractVersion,
        @NotBlank(message = "otpCode must not be blank")
        @Pattern(regexp = "^[0-9]{6}$", message = "otpCode must contain exactly six digits")
        @JsonDeserialize(using = InternalContractStringDeserializer.class)
        String otpCode) {

    @Override
    public String toString() {
        return "InternalContractSignatureRequest[contractVersion=REDACTED, otpCode=REDACTED]";
    }
}
