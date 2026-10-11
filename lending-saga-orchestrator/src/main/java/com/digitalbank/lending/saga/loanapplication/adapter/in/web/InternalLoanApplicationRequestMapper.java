package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationQuery;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractCommand;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Maps raw path and trusted headers into validated application input.
 *
 * <p>UUID text is checked before parsing can hide a non-canonical value.
 * Customer headers, OTP, and contract version are not normalized. Invalid
 * input produces a safe transport exception without copying its values.</p>
 */
@Component
final class InternalLoanApplicationRequestMapper {

    /**
     * Creates an owned read query from the original HTTP values.
     *
     * @param loanApplicationId canonical UUID v4 path value
     * @param customerSubject trusted subject, already trimmed, at most 128 characters
     * @param cifCode trusted uppercase alphanumeric CIF code
     * @param correlationId original required UUID v4 header, not a generated fallback
     * @return validated query for the existing read use case
     * @throws InternalLoanApplicationRequestException when any input is invalid
     */
    GetLoanApplicationQuery toQuery(
            String loanApplicationId,
            String customerSubject,
            String cifCode,
            String correlationId) {
        try {
            return new GetLoanApplicationQuery(
                    parseUuidV4(loanApplicationId),
                    customerSubject,
                    cifCode,
                    parseUuidV4(correlationId));
        } catch (IllegalArgumentException exception) {
            throw new InternalLoanApplicationRequestException();
        }
    }

    /**
     * Creates a signing command without changing the version or OTP text.
     *
     * <p>The command constructor repeats structural validation. It does
     * not verify the OTP value or decide ownership and application state.</p>
     */
    SignLoanContractCommand toCommand(
            String loanApplicationId,
            String customerSubject,
            String cifCode,
            String correlationId,
            InternalContractSignatureRequest request) {
        if (request == null) {
            throw new InternalLoanApplicationRequestException();
        }
        try {
            return new SignLoanContractCommand(
                    parseUuidV4(loanApplicationId),
                    customerSubject,
                    cifCode,
                    parseUuidV4(correlationId),
                    request.contractVersion(),
                    request.otpCode());
        } catch (IllegalArgumentException exception) {
            throw new InternalLoanApplicationRequestException();
        }
    }

    private static UUID parseUuidV4(String value) {
        if (value == null) {
            throw new InternalLoanApplicationRequestException();
        }
        UUID uuid = UUID.fromString(value);
        if (uuid.version() != 4 || uuid.variant() != 2 || !uuid.toString().equals(value)) {
            throw new InternalLoanApplicationRequestException();
        }
        return uuid;
    }
}
