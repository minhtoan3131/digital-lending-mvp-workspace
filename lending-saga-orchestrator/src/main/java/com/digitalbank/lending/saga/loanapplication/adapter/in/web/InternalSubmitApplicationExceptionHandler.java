package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import com.digitalbank.lending.saga.idempotency.api.IdempotencyPayloadConflictException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyReplayUnavailableException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRequestInProgressException;
import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
import com.digitalbank.lending.saga.platform.error.ApiErrorResponse;
import com.digitalbank.lending.saga.platform.error.SagaApiErrorResponseFactory;
import com.digitalbank.lending.saga.platform.error.SagaErrorCode;
import com.digitalbank.lending.saga.platform.runtime.SagaIdempotencyProperties;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import jakarta.servlet.http.HttpServletRequest;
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
 * Maps internal submit failures to safe machine-readable errors.
 *
 * <p>The advice is limited to {@link InternalSubmitApplicationController}.
 * Existing foundation endpoints keep their current error behavior.</p>
 *
 * <p>Logs contain only safe classifications and correlation IDs. Raw body,
 * trusted header values, SQL details, and exception messages are not logged.</p>
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = InternalSubmitApplicationController.class)
final class InternalSubmitApplicationExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(
            InternalSubmitApplicationExceptionHandler.class
    );

    private final SagaApiErrorResponseFactory responseFactory;
    private final SagaIdempotencyProperties idempotencyProperties;

    InternalSubmitApplicationExceptionHandler(
            SagaApiErrorResponseFactory responseFactory,
            SagaIdempotencyProperties idempotencyProperties) {
        this.responseFactory = responseFactory;
        this.idempotencyProperties = idempotencyProperties;
    }

    @ExceptionHandler(InternalSubmitApplicationRequestException.class)
    ResponseEntity<ApiErrorResponse> handleRequestFailure(
            InternalSubmitApplicationRequestException exception,
            HttpServletRequest request) {
        SagaErrorCode code = switch (exception.reason()) {
            case VALIDATION_FAILED -> SagaErrorCode.REQUEST_VALIDATION_FAILED;
            case IDEMPOTENCY_KEY_INVALID -> SagaErrorCode.IDEMPOTENCY_KEY_INVALID;
        };

        log.warn(
                "Internal submit request rejected. correlationId={} reason={}",
                correlationId(request),
                exception.reason()
        );
        return response(HttpStatus.BAD_REQUEST, code, request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiErrorResponse> handleBeanValidation(
            MethodArgumentNotValidException exception,
            HttpServletRequest request) {
        log.warn(
                "Internal submit body validation failed. correlationId={}",
                correlationId(request)
        );
        return response(
                HttpStatus.BAD_REQUEST,
                SagaErrorCode.REQUEST_VALIDATION_FAILED,
                request
        );
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ApiErrorResponse> handleMissingHeader(
            MissingRequestHeaderException exception,
            HttpServletRequest request) {
        SagaErrorCode code = InternalSubmitApplicationController
                .IDEMPOTENCY_KEY_HEADER
                .equals(exception.getHeaderName())
                ? SagaErrorCode.IDEMPOTENCY_KEY_REQUIRED
                : SagaErrorCode.REQUEST_VALIDATION_FAILED;

        log.warn(
                "Required internal submit header is missing. correlationId={} header={}",
                correlationId(request),
                exception.getHeaderName()
        );
        return response(HttpStatus.BAD_REQUEST, code, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiErrorResponse> handleUnreadableBody(
            HttpMessageNotReadableException exception,
            HttpServletRequest request) {
        SagaErrorCode code = hasCause(
                exception,
                UnrecognizedPropertyException.class
        )
                ? SagaErrorCode.REQUEST_UNKNOWN_FIELD
                : SagaErrorCode.REQUEST_VALIDATION_FAILED;

        log.warn(
                "Internal submit JSON was rejected. correlationId={} reason={}",
                correlationId(request),
                code
        );
        return response(HttpStatus.BAD_REQUEST, code, request);
    }

    @ExceptionHandler(IdempotencyRequestInProgressException.class)
    ResponseEntity<ApiErrorResponse> handleInProgress(
            IdempotencyRequestInProgressException exception,
            HttpServletRequest request) {
        String correlationId = correlationId(request);
        String retryAfter = Integer.toString(
                idempotencyProperties.requestInProgressRetryAfterSeconds()
        );

        log.warn(
                "Internal submit is already processing. correlationId={}",
                correlationId
        );
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .header(CorrelationContext.HEADER_NAME, correlationId)
                .header(HttpHeaders.RETRY_AFTER, retryAfter)
                .body(responseFactory.create(
                        SagaErrorCode.IDEMPOTENCY_REQUEST_IN_PROGRESS,
                        correlationId
                ));
    }

    @ExceptionHandler(IdempotencyPayloadConflictException.class)
    ResponseEntity<ApiErrorResponse> handlePayloadConflict(
            IdempotencyPayloadConflictException exception,
            HttpServletRequest request) {
        log.warn(
                "Internal submit payload conflict. correlationId={}",
                correlationId(request)
        );
        return response(
                HttpStatus.CONFLICT,
                SagaErrorCode.IDEMPOTENCY_PAYLOAD_CONFLICT,
                request
        );
    }

    @ExceptionHandler(IdempotencyReplayUnavailableException.class)
    ResponseEntity<ApiErrorResponse> handleReplayUnavailable(
            IdempotencyReplayUnavailableException exception,
            HttpServletRequest request) {
        log.error(
                "Internal submit replay is unavailable. correlationId={}",
                correlationId(request)
        );
        return response(
                HttpStatus.INTERNAL_SERVER_ERROR,
                SagaErrorCode.INTERNAL_PROCESSING_ERROR,
                request
        );
    }

    private ResponseEntity<ApiErrorResponse> response(
            HttpStatus status,
            SagaErrorCode code,
            HttpServletRequest request) {
        String correlationId = correlationId(request);
        return ResponseEntity.status(status)
                .header(CorrelationContext.HEADER_NAME, correlationId)
                .body(responseFactory.create(code, correlationId));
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
        Object value = request.getAttribute(CorrelationContext.REQUEST_ATTRIBUTE);
        if (value instanceof String correlationId && !correlationId.isBlank()) {
            return correlationId;
        }

        String current = CorrelationContext.currentOrNull();
        return current == null || current.isBlank() ? "unknown" : current;
    }
}
