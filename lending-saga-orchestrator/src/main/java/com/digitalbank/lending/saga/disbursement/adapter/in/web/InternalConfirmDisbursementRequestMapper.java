package com.digitalbank.lending.saga.disbursement.adapter.in.web;

import com.digitalbank.lending.saga.disbursement.adapter.in.web.InternalConfirmDisbursementRequestException.Reason;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementCommand;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Turns raw HTTP input into a {@link ConfirmDisbursementCommand}.
 *
 * <p>It checks the shape only. It does not check the owner, the state or the amount of the
 * application. It never reads customer identity from the body.</p>
 */
@Component
final class InternalConfirmDisbursementRequestMapper {

    ConfirmDisbursementCommand toCommand(
            String loanApplicationId,
            String customerSubject,
            String cifCode,
            String idempotencyKey,
            String correlationId,
            InternalConfirmDisbursementRequest request) {
        UUID parsedCorrelationId = parseUuidV4(
                correlationId, Reason.VALIDATION_FAILED, "correlationId must be UUID v4");
        UUID parsedKey = parseUuidV4(
                idempotencyKey, Reason.IDEMPOTENCY_KEY_INVALID, "idempotencyKey must be UUID v4");
        UUID parsedApplicationId = parseUuidV4(
                loanApplicationId, Reason.VALIDATION_FAILED, "loanApplicationId must be UUID v4");
        if (request == null || request.approvedAmount() == null) {
            throw validationFailure("approvedAmount is required");
        }

        try {
            return new ConfirmDisbursementCommand(
                    parsedApplicationId,
                    customerSubject,
                    cifCode,
                    parsedCorrelationId,
                    parsedKey,
                    request.approvedAmount());
        } catch (IllegalArgumentException exception) {
            // The command constructor checks identity text and the amount. Do not copy its text.
            throw validationFailure("confirm disbursement input is invalid");
        }
    }

    private static UUID parseUuidV4(String value, Reason reason, String message) {
        try {
            UUID uuid = UUID.fromString(value);
            // fromString accepts short forms. The canonical text check rejects them.
            if (uuid.version() == 4 && uuid.variant() == 2 && uuid.toString().equals(value)) {
                return uuid;
            }
        } catch (IllegalArgumentException exception) {
            // Fall through to the rejection below.
        }
        throw new InternalConfirmDisbursementRequestException(reason, message);
    }

    private static InternalConfirmDisbursementRequestException validationFailure(String message) {
        return new InternalConfirmDisbursementRequestException(Reason.VALIDATION_FAILED, message);
    }
}
