package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Contains only public contract-signing input, never customer identity or state.
 *
 * <p>The version is compared as exact text. The OTP remains transient input;
 * format validation does not verify its value. The dedicated JSON reader
 * rejects non-string values and unsupported or ambiguous request fields.</p>
 */
@JsonDeserialize(using = SignLoanContractRequestDeserializer.class)
public record SignLoanContractRequest(
        @NotBlank(message = "contractVersion is required")
        @Size(max = 16, message = "contractVersion must not exceed 16 characters")
        @Pattern(regexp = "^[0-9]+\\.[0-9]+$", message = "contractVersion has an invalid format")
        String contractVersion,
        @NotBlank(message = "otpCode is required")
        @Pattern(regexp = "^[0-9]{6}$", message = "otpCode must contain exactly six digits")
        String otpCode) {

    /**
     * Hides all submitted values from accidental string conversion, including
     * invalid version input that may itself contain sensitive text.
     */
    @Override
    public String toString() {
        return "SignLoanContractRequest[contractVersion=REDACTED, otpCode=REDACTED]";
    }
}
