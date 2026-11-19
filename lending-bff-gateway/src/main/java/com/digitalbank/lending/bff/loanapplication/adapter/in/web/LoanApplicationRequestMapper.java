package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.digitalbank.lending.bff.foundation.context.RequestContext;
import com.digitalbank.lending.bff.loanapplication.application.ConfirmDisbursementCommand;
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

    public GetLoanApplicationQuery toQuery(RequestContext context, String rawApplicationId) {
        return new GetLoanApplicationQuery(context, parseLoanApplicationId(rawApplicationId));
    }

    /**
     * Keeps the exact version text and all six OTP digits. Nothing is trimmed.
     */
    public SignLoanContractCommand toCommand(
            RequestContext context,
            String rawApplicationId,
            SignLoanContractRequest request) {
        return new SignLoanContractCommand(context, parseLoanApplicationId(rawApplicationId),
                request.contractVersion(), request.otpCode());
    }

    /**
     * Maps one confirmation. The application ID is checked first, then the idempotency key.
     * The amount was already checked by the request type.
     */
    public ConfirmDisbursementCommand toConfirmDisbursementCommand(
            RequestContext context,
            String rawApplicationId,
            String rawIdempotencyKey,
            ConfirmDisbursementRequest request) {
        UUID applicationId = parseLoanApplicationId(rawApplicationId);
        UUID idempotencyKey = parseCanonicalUuidV4(
                rawIdempotencyKey, LoanApplicationRequestException.Reason.IDEMPOTENCY_KEY_INVALID);
        return new ConfirmDisbursementCommand(
                context, applicationId, idempotencyKey, request.approvedAmount());
    }

    private static UUID parseLoanApplicationId(String rawApplicationId) {
        return parseCanonicalUuidV4(
                rawApplicationId, LoanApplicationRequestException.Reason.VALIDATION_FAILED);
    }

    /** Rejects non-canonical text, other UUID versions, and other UUID variants. */
    private static UUID parseCanonicalUuidV4(
            String rawValue,
            LoanApplicationRequestException.Reason reason) {
        if (rawValue == null || rawValue.length() != 36) {
            throw new LoanApplicationRequestException(reason);
        }
        UUID parsed;
        try {
            parsed = UUID.fromString(rawValue);
        } catch (IllegalArgumentException exception) {
            throw new LoanApplicationRequestException(reason);
        }
        if (!parsed.toString().equals(rawValue)
                || parsed.version() != 4 || parsed.variant() != 2) {
            throw new LoanApplicationRequestException(reason);
        }
        return parsed;
    }
}
