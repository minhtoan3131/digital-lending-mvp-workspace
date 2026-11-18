package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationQuery;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractCommand;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Maps raw path and trusted headers into validated application input.
 *
 * <p>UUID text is checked before parsing. Customer headers, OTP and contract version are not
 * normalized. Invalid input gives a safe exception without the rejected values.</p>
 */
@Component
final class InternalLoanApplicationRequestMapper {

    /**
     * @param correlationId original required UUID v4 header, not a generated fallback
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
