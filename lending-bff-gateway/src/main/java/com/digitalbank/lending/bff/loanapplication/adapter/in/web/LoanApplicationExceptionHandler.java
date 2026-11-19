package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.digitalbank.lending.bff.loanapplication.application.ContractSigningUnavailableException;
import com.digitalbank.lending.bff.loanapplication.application
        .DisbursementConfirmationUnavailableException;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationQueryTimeoutException;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationQueryUnavailableException;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationRejectedException;
import com.digitalbank.lending.bff.platform.correlation.CorrelationIdResolver;
import com.digitalbank.lending.bff.platform.error.ApiErrorResponse;
import com.digitalbank.lending.bff.platform.error.BffErrorCode;
import com.digitalbank.lending.bff.platform.security.LoanApplicationPublicRoutes;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps read, sign and disbursement confirmation failures to stable, safe HTTP errors. It applies
 * only to {@link LoanApplicationController}. Responses and logs never include submitted values, rejected
 * values, raw exceptions or downstream bodies.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = LoanApplicationController.class)
final class LoanApplicationExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(
            LoanApplicationExceptionHandler.class);

    private final Clock clock;

    LoanApplicationExceptionHandler(Clock clock) {
        this.clock = clock;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiErrorResponse> handleValidation(
            MethodArgumentNotValidException exception,
            HttpServletRequest request) {
        return response(BffErrorCode.REQUEST_VALIDATION_FAILED, request);
    }

    @ExceptionHandler(LoanApplicationRequestException.class)
    ResponseEntity<ApiErrorResponse> handleInvalidRequest(
            LoanApplicationRequestException exception,
            HttpServletRequest request) {
        BffErrorCode code = switch (exception.reason()) {
            case VALIDATION_FAILED -> BffErrorCode.REQUEST_VALIDATION_FAILED;
            case IDEMPOTENCY_KEY_INVALID -> BffErrorCode.IDEMPOTENCY_KEY_INVALID;
        };
        return response(code, request);
    }

    /** Only the idempotency key header is required on these routes. */
    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ApiErrorResponse> handleMissingHeader(
            MissingRequestHeaderException exception,
            HttpServletRequest request) {
        BffErrorCode code = SubmitLoanApplicationController.IDEMPOTENCY_KEY_HEADER
                .equals(exception.getHeaderName())
                ? BffErrorCode.IDEMPOTENCY_KEY_REQUIRED : BffErrorCode.REQUEST_VALIDATION_FAILED;
        return response(code, request);
    }

    /** Classifies JSON errors by exception type, never by raw parser messages. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiErrorResponse> handleJson(
            HttpMessageNotReadableException exception,
            HttpServletRequest request) {
        BffErrorCode code = hasCause(exception, UnrecognizedPropertyException.class)
                ? BffErrorCode.REQUEST_UNKNOWN_FIELD : BffErrorCode.REQUEST_VALIDATION_FAILED;
        return response(code, request);
    }

    /**
     * Maps only the known safe rejection codes.
     */
    @ExceptionHandler(LoanApplicationRejectedException.class)
    ResponseEntity<ApiErrorResponse> handleRejected(
            LoanApplicationRejectedException exception,
            HttpServletRequest request) {
        BffErrorCode code = switch (exception.reason()) {
            case REQUEST_VALIDATION_FAILED -> BffErrorCode.REQUEST_VALIDATION_FAILED;
            case REQUEST_UNKNOWN_FIELD -> BffErrorCode.REQUEST_UNKNOWN_FIELD;
            case IDEMPOTENCY_KEY_REQUIRED -> BffErrorCode.IDEMPOTENCY_KEY_REQUIRED;
            case IDEMPOTENCY_KEY_INVALID -> BffErrorCode.IDEMPOTENCY_KEY_INVALID;
            case RESOURCE_NOT_FOUND -> BffErrorCode.RESOURCE_NOT_FOUND;
            case IDEMPOTENCY_PAYLOAD_CONFLICT -> BffErrorCode.IDEMPOTENCY_PAYLOAD_CONFLICT;
            case APPLICATION_STATE_CONFLICT -> BffErrorCode.APPLICATION_STATE_CONFLICT;
            case DISBURSEMENT_CONFIRMATION_INVALID ->
                    BffErrorCode.DISBURSEMENT_CONFIRMATION_INVALID;
            case CONCURRENT_UPDATE_CONFLICT -> BffErrorCode.CONCURRENT_UPDATE_CONFLICT;
            case OTP_VERIFICATION_FAILED -> BffErrorCode.OTP_VERIFICATION_FAILED;
        };
        return response(code, request);
    }

    @ExceptionHandler(LoanApplicationQueryUnavailableException.class)
    ResponseEntity<ApiErrorResponse> handleQueryUnavailable(
            LoanApplicationQueryUnavailableException exception,
            HttpServletRequest request) {
        return response(BffErrorCode.SERVICE_TEMPORARILY_UNAVAILABLE, request);
    }

    @ExceptionHandler(LoanApplicationQueryTimeoutException.class)
    ResponseEntity<ApiErrorResponse> handleQueryTimeout(
            LoanApplicationQueryTimeoutException exception,
            HttpServletRequest request) {
        return response(BffErrorCode.UPSTREAM_TIMEOUT, request);
    }

    /**
     * Returns safe unavailability for a write without assuming whether Saga committed.
     * This includes the ambiguous transport and timeout outcomes.
     */
    @ExceptionHandler({
            ContractSigningUnavailableException.class,
            DisbursementConfirmationUnavailableException.class
    })
    ResponseEntity<ApiErrorResponse> handleWriteUnavailable(
            Exception exception,
            HttpServletRequest request) {
        return response(BffErrorCode.SERVICE_TEMPORARILY_UNAVAILABLE, request);
    }

    /** BFF programming failures are not reclassified as client validation errors. */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiErrorResponse> handleUnexpected(
            Exception exception,
            HttpServletRequest request) {
        return response(BffErrorCode.INTERNAL_PROCESSING_ERROR, request);
    }

    private ResponseEntity<ApiErrorResponse> response(
            BffErrorCode code,
            HttpServletRequest request) {
        PublicError error = errorFor(code);
        String correlationId = CorrelationIdResolver.from(request);
        // Do not pass the exception, URI, or request body to the logger.
        log.warn(
                "Public application operation failed. operation={} code={} correlationId={}",
                operation(request),
                code,
                correlationId
        );
        return ResponseEntity.status(error.status())
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Correlation-ID", correlationId)
                .body(ApiErrorResponse.of(code.name(), error.message(), error.retryable(),
                        List.of(), correlationId, Instant.now(clock)));
    }

    /**
     * Uses a fixed label, never request data or the URI.
     */
    private static String operation(HttpServletRequest request) {
        if (LoanApplicationPublicRoutes.DISBURSEMENT.matches(request)) {
            return "CONFIRM_DISBURSEMENT";
        }
        if (LoanApplicationPublicRoutes.SIGN.matches(request)) {
            return "SIGN_CONTRACT";
        }
        return "READ_APPLICATION";
    }

    /** Keeps status, message, and retryability in one explicit policy table. */
    private static PublicError errorFor(BffErrorCode code) {
        return switch (code) {
            case REQUEST_VALIDATION_FAILED -> new PublicError(
                    HttpStatus.BAD_REQUEST, "The request is invalid.", false);
            case REQUEST_UNKNOWN_FIELD -> new PublicError(
                    HttpStatus.BAD_REQUEST, "The request contains an unsupported field.", false);
            case RESOURCE_NOT_FOUND -> new PublicError(
                    HttpStatus.NOT_FOUND, "The requested resource was not found.", false);
            case APPLICATION_STATE_CONFLICT -> new PublicError(HttpStatus.CONFLICT,
                    "The application is not in a valid state for this operation.", false);
            case CONCURRENT_UPDATE_CONFLICT -> new PublicError(
                    HttpStatus.CONFLICT, "The application was updated by another request.", true);
            case IDEMPOTENCY_KEY_REQUIRED -> new PublicError(
                    HttpStatus.BAD_REQUEST, "The idempotency key is required.", false);
            case IDEMPOTENCY_KEY_INVALID -> new PublicError(
                    HttpStatus.BAD_REQUEST, "The idempotency key is invalid.", false);
            case IDEMPOTENCY_PAYLOAD_CONFLICT -> new PublicError(HttpStatus.CONFLICT,
                    "The idempotency key was already used with different data.", false);
            case DISBURSEMENT_CONFIRMATION_INVALID -> new PublicError(
                    HttpStatus.CONFLICT, "The disbursement confirmation is not valid.", false);
            case OTP_VERIFICATION_FAILED -> new PublicError(
                    HttpStatus.UNPROCESSABLE_ENTITY, "The OTP could not be verified.", false);
            case SERVICE_TEMPORARILY_UNAVAILABLE -> new PublicError(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "The service is temporarily unavailable.", true);
            case UPSTREAM_TIMEOUT -> new PublicError(
                    HttpStatus.GATEWAY_TIMEOUT, "The service did not respond in time.", true);
            case INTERNAL_PROCESSING_ERROR -> new PublicError(
                    HttpStatus.INTERNAL_SERVER_ERROR, "The request could not be processed.", true);
            default -> throw new IllegalArgumentException(
                    "Unsupported public application error code");
        };
    }

    private static boolean hasCause(Throwable exception, Class<? extends Throwable> expectedType) {
        for (Throwable current = exception; current != null; current = current.getCause()) {
            if (expectedType.isInstance(current)) {
                return true;
            }
        }
        return false;
    }

    private record PublicError(HttpStatus status, String message, boolean retryable) {
    }
}
