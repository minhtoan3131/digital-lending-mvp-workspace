package com.digitalbank.lending.bff.loanapplication.application;

import com.digitalbank.lending.bff.foundation.context.RequestContext;
import java.util.UUID;

/**
 * Requests signing of one exact contract version for a verified customer.
 *
 * <p>The OTP is transient input. It must not be persisted, logged, or copied
 * into an exception. Format checks do not decide whether the OTP is valid.</p>
 *
 * @param contractVersion exact version text, at most 16 characters, in digits.digits form
 * @param otpCode exactly six ASCII digits, including any leading zero
 */
public record SignLoanContractCommand(
        RequestContext requestContext,
        UUID loanApplicationId,
        String contractVersion,
        String otpCode) {

    public SignLoanContractCommand {
        // Reuse the ID and correlation boundary rules without making a network call.
        new GetLoanApplicationQuery(requestContext, loanApplicationId);
        if (contractVersion == null || contractVersion.length() > 16
                || !contractVersion.matches("^[0-9]+\\.[0-9]+$")) {
            throw new IllegalArgumentException("contractVersion has an invalid format");
        }
        if (otpCode == null || !otpCode.matches("^[0-9]{6}$")) {
            throw new IllegalArgumentException("otpCode must contain exactly six digits");
        }
    }

    /** Prevents accidental string conversion from exposing identity or the OTP. */
    @Override
    public String toString() {
        return "SignLoanContractCommand[loanApplicationId=" + loanApplicationId
                + ", contractVersion=" + contractVersion + ", otpCode=REDACTED]";
    }
}
