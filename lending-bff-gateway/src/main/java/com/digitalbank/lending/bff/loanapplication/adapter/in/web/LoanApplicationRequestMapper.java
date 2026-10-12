package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.digitalbank.lending.bff.foundation.context.RequestContext;
import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationQuery;
import com.digitalbank.lending.bff.loanapplication.application.SignLoanContractCommand;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Maps the public resource ID to application input after strict path validation.
 * The caller must supply context built from the verified customer token.
 */
@Component
public final class LoanApplicationRequestMapper {

    /** Creates a read query without accepting identity from public request fields. */
    public GetLoanApplicationQuery toQuery(RequestContext context, String rawApplicationId) {
        return new GetLoanApplicationQuery(context, parseLoanApplicationId(rawApplicationId));
    }

    /**
     * Creates one signing command from trusted context and validated public input.
     * Exact version text and all six OTP digits are preserved without trimming.
     */
    public SignLoanContractCommand toCommand(
            RequestContext context,
            String rawApplicationId,
            SignLoanContractRequest request) {
        return new SignLoanContractCommand(context, parseLoanApplicationId(rawApplicationId),
                request.contractVersion(), request.otpCode());
    }

    /** Rejects non-canonical text, other UUID versions, and other UUID variants. */
    private static UUID parseLoanApplicationId(String rawApplicationId) {
        if (rawApplicationId == null || rawApplicationId.length() != 36) {
            throw new LoanApplicationRequestException();
        }
        UUID parsed;
        try {
            parsed = UUID.fromString(rawApplicationId);
        } catch (IllegalArgumentException exception) {
            throw new LoanApplicationRequestException();
        }
        if (!parsed.toString().equals(rawApplicationId)
                || parsed.version() != 4 || parsed.variant() != 2) {
            throw new LoanApplicationRequestException();
        }
        return parsed;
    }
}
