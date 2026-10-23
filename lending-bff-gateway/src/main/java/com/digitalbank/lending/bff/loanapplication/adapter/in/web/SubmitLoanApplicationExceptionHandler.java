package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import com.digitalbank.lending.bff.loanapplication.application.SubmissionRejectedException;
import com.digitalbank.lending.bff.loanapplication.application.SubmissionUnavailableException;
import com.digitalbank.lending.bff.platform.correlation.CorrelationIdResolver;
import com.digitalbank.lending.bff.platform.error.ApiErrorResponse;
import com.digitalbank.lending.bff.platform.error.BffErrorCode;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps public submit failures to safe, stable API errors.
 *
 * <p>The advice applies only to {@link SubmitLoanApplicationController}.
 * Existing BFF features keep their current error behavior.</p>
 *
 * <p>Logs contain classifications and correlation IDs only. They do not
 * contain tokens, trusted identity, request bodies, loan purpose, account
 * references, document lists, or raw downstream errors.</p>
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = SubmitLoanApplicationController.class)
final class SubmitLoanApplicationExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(
            SubmitLoanApplicationExceptionHandler.class
    );

    private final Clock clock;

    SubmitLoanApplicationExceptionHandler(Clock clock) {
        this.clock = clock;
    }

    @ExceptionHandler(SubmitLoanApplicationRequestException.class)
    ResponseEntity<ApiErrorResponse> handleRequestMapping(
            SubmitLoanApplicationRequestException exception,
            HttpServletRequest request) {
        BffErrorCode code = switch (exception.reason()) {
            case VALIDATION_FAILED ->
                    BffErrorCode.REQUEST_VALIDATION_FAILED;
            case IDEMPOTENCY_KEY_INVALID ->
                    BffErrorCode.IDEMPOTENCY_KEY_INVALID;
        };

        log.warn(
                "Public submit request rejected. correlationId={} reason={}",
                correlationId(request),
                exception.reason()
        );
        return response(HttpStatus.BAD_REQUEST, code, false, request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiErrorResponse> handleBeanValidation(
            MethodArgumentNotValidException exception,
            HttpServletRequest request) {
        log.warn(
                "Public submit body validation failed. correlationId={}",
                correlationId(request)
        );
        return response(
                HttpStatus.BAD_REQUEST,
                BffErrorCode.REQUEST_VALIDATION_FAILED,
                false,
                request
        );
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ApiErrorResponse> handleMissingHeader(
            MissingRequestHeaderException exception,
            HttpServletRequest request) {
        BffErrorCode code = SubmitLoanApplicationController
                .IDEMPOTENCY_KEY_HEADER
                .equals(exception.getHeaderName())
                ? BffErrorCode.IDEMPOTENCY_KEY_REQUIRED
                : BffErrorCode.REQUEST_VALIDATION_FAILED;

        log.warn(
                "Required public submit header is missing. "
                        + "correlationId={} header={}",
                correlationId(request),
                exception.getHeaderName()
        );
        return response(HttpStatus.BAD_REQUEST, code, false, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiErrorResponse> handleUnreadableBody(
            HttpMessageNotReadableException exception,
            HttpServletRequest request) {
        BffErrorCode code = hasCause(
                exception,
                UnrecognizedPropertyException.class
        )
                ? BffErrorCode.REQUEST_UNKNOWN_FIELD
                : BffErrorCode.REQUEST_VALIDATION_FAILED;

        // Log only stable classification. The JSON field name is attacker-controlled.
        log.warn(
                "Public request rejected. operation=SUBMIT_APPLICATION "
                        + "code={} correlationId={}",
                code,
                correlationId(request)
        );
        return response(HttpStatus.BAD_REQUEST, code, false, request);
    }

    @ExceptionHandler(SubmissionRejectedException.class)
    ResponseEntity<ApiErrorResponse> handleSagaRejection(
            SubmissionRejectedException exception,
            HttpServletRequest request) {
        return switch (exception.reason()) {
            case REQUEST_VALIDATION_FAILED -> response(
                    HttpStatus.BAD_REQUEST,
                    BffErrorCode.REQUEST_VALIDATION_FAILED,
                    false,
                    request
            );
            case REQUEST_UNKNOWN_FIELD -> response(
                    HttpStatus.BAD_REQUEST,
                    BffErrorCode.REQUEST_UNKNOWN_FIELD,
                    false,
                    request
            );
            case IDEMPOTENCY_KEY_REQUIRED -> response(
                    HttpStatus.BAD_REQUEST,
                    BffErrorCode.IDEMPOTENCY_KEY_REQUIRED,
                    false,
                    request
            );
            case IDEMPOTENCY_KEY_INVALID -> response(
                    HttpStatus.BAD_REQUEST,
                    BffErrorCode.IDEMPOTENCY_KEY_INVALID,
                    false,
                    request
            );
            case IDEMPOTENCY_PAYLOAD_CONFLICT -> response(
                    HttpStatus.CONFLICT,
                    BffErrorCode.IDEMPOTENCY_PAYLOAD_CONFLICT,
                    false,
                    request
            );
            case IDEMPOTENCY_REQUEST_IN_PROGRESS -> inProgressResponse(
                    exception.retryAfterSeconds(),
                    request
            );
        };
    }

    @ExceptionHandler(SubmissionUnavailableException.class)
    ResponseEntity<ApiErrorResponse> handleUnavailable(
            SubmissionUnavailableException exception,
            HttpServletRequest request) {
        log.warn(
                "Saga submit call is unavailable. correlationId={}",
                correlationId(request)
        );
        return response(
                HttpStatus.SERVICE_UNAVAILABLE,
                BffErrorCode.SERVICE_TEMPORARILY_UNAVAILABLE,
                true,
                request
        );
    }

    private ResponseEntity<ApiErrorResponse> inProgressResponse(
            int retryAfterSeconds,
            HttpServletRequest request) {
        String correlationId = correlationId(request);
        ApiErrorResponse body = body(
                BffErrorCode.IDEMPOTENCY_REQUEST_IN_PROGRESS,
                true,
                correlationId
        );

        return ResponseEntity.status(HttpStatus.CONFLICT)
                .header(
                        HttpHeaders.RETRY_AFTER,
                        Integer.toString(retryAfterSeconds)
                )
                .body(body);
    }

    private ResponseEntity<ApiErrorResponse> response(
            HttpStatus status,
            BffErrorCode code,
            boolean retryable,
            HttpServletRequest request) {
        String correlationId = correlationId(request);
        return ResponseEntity.status(status)
                .body(body(code, retryable, correlationId));
    }

    private ApiErrorResponse body(
            BffErrorCode code,
            boolean retryable,
            String correlationId) {
        return ApiErrorResponse.of(
                code.name(),
                messageFor(code),
                retryable,
                List.of(),
                correlationId,
                Instant.now(clock)
        );
    }

    private static String messageFor(BffErrorCode code) {
        return switch (code) {
            case REQUEST_VALIDATION_FAILED -> "The request is invalid";
            case REQUEST_UNKNOWN_FIELD ->
                    "The request contains an unsupported field";
            case IDEMPOTENCY_KEY_REQUIRED ->
                    "The idempotency key is required";
            case IDEMPOTENCY_KEY_INVALID ->
                    "The idempotency key is invalid";
            case IDEMPOTENCY_REQUEST_IN_PROGRESS ->
                    "The request is still being processed";
            case IDEMPOTENCY_PAYLOAD_CONFLICT ->
                    "The idempotency key was used with different data";
            case SERVICE_TEMPORARILY_UNAVAILABLE ->
                    "The service is temporarily unavailable";
            default -> "The request cannot be processed";
        };
    }

    private static boolean hasCause(
            Throwable exception,
            Class<? extends Throwable> expectedType) {
        Throwable current = exception;
        while (current != null) {
            if (expectedType.isInstance(current)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static String correlationId(HttpServletRequest request) {
        return CorrelationIdResolver.from(request);
    }
}

