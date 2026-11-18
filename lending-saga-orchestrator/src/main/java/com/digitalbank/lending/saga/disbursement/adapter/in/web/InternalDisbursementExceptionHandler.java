package com.digitalbank.lending.saga.disbursement.adapter.in.web;

import com.digitalbank.lending.saga.disbursement.application.port.in.DisbursementConfirmationInvalidException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyPayloadConflictException;
import com.digitalbank.lending.saga.loanapplication.api.ApplicationStateConflictException;
import com.digitalbank.lending.saga.loanapplication.api.ConcurrentLoanApplicationUpdateException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationNotFoundException;
import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
import com.digitalbank.lending.saga.platform.error.ApiErrorResponse;
import com.digitalbank.lending.saga.platform.error.SagaApiErrorResponseFactory;
import com.digitalbank.lending.saga.platform.error.SagaErrorCode;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps every failure of the internal disbursement endpoint to a stable error code.
 *
 * <p>The last method catches all other exceptions, so no old or raw error code reaches the BFF.
 * That includes a failed audit write and an unreadable replay. Logs hold only the error code and
 * the correlation ID. They never hold the body, header values or exception messages.</p>
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = InternalDisbursementController.class)
final class InternalDisbursementExceptionHandler {

    private static final Logger log =
            LoggerFactory.getLogger(InternalDisbursementExceptionHandler.class);

    private final SagaApiErrorResponseFactory responseFactory;

    InternalDisbursementExceptionHandler(SagaApiErrorResponseFactory responseFactory) {
        this.responseFactory = responseFactory;
    }

    @ExceptionHandler(InternalConfirmDisbursementRequestException.class)
    ResponseEntity<ApiErrorResponse> handleRequestFailure(
            InternalConfirmDisbursementRequestException exception,
            HttpServletRequest request) {
        SagaErrorCode code = switch (exception.reason()) {
            case VALIDATION_FAILED -> SagaErrorCode.REQUEST_VALIDATION_FAILED;
            case IDEMPOTENCY_KEY_INVALID -> SagaErrorCode.IDEMPOTENCY_KEY_INVALID;
        };
        return reject(HttpStatus.BAD_REQUEST, code, request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiErrorResponse> handleBeanValidation(HttpServletRequest request) {
        return reject(HttpStatus.BAD_REQUEST, SagaErrorCode.REQUEST_VALIDATION_FAILED, request);
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ApiErrorResponse> handleMissingHeader(
            MissingRequestHeaderException exception,
            HttpServletRequest request) {
        boolean keyMissing = InternalDisbursementController.IDEMPOTENCY_KEY_HEADER
                .equals(exception.getHeaderName());
        SagaErrorCode code = keyMissing
                ? SagaErrorCode.IDEMPOTENCY_KEY_REQUIRED
                : SagaErrorCode.REQUEST_VALIDATION_FAILED;
        return reject(HttpStatus.BAD_REQUEST, code, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiErrorResponse> handleUnreadableBody(
            HttpMessageNotReadableException exception,
            HttpServletRequest request) {
        SagaErrorCode code = hasCause(exception, UnrecognizedPropertyException.class)
                ? SagaErrorCode.REQUEST_UNKNOWN_FIELD
                : SagaErrorCode.REQUEST_VALIDATION_FAILED;
        return reject(HttpStatus.BAD_REQUEST, code, request);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ApiErrorResponse> handleUnsupportedMedia(HttpServletRequest request) {
        return reject(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE, SagaErrorCode.REQUEST_VALIDATION_FAILED, request);
    }

    @ExceptionHandler(LoanApplicationNotFoundException.class)
    ResponseEntity<ApiErrorResponse> handleNotFound(HttpServletRequest request) {
        return reject(HttpStatus.NOT_FOUND, SagaErrorCode.RESOURCE_NOT_FOUND, request);
    }

    @ExceptionHandler(ApplicationStateConflictException.class)
    ResponseEntity<ApiErrorResponse> handleStateConflict(HttpServletRequest request) {
        return reject(HttpStatus.CONFLICT, SagaErrorCode.APPLICATION_STATE_CONFLICT, request);
    }

    @ExceptionHandler(DisbursementConfirmationInvalidException.class)
    ResponseEntity<ApiErrorResponse> handleInvalidConfirmation(HttpServletRequest request) {
        return reject(
                HttpStatus.CONFLICT, SagaErrorCode.DISBURSEMENT_CONFIRMATION_INVALID, request);
    }

    @ExceptionHandler(ConcurrentLoanApplicationUpdateException.class)
    ResponseEntity<ApiErrorResponse> handleConcurrentUpdate(HttpServletRequest request) {
        return reject(HttpStatus.CONFLICT, SagaErrorCode.CONCURRENT_UPDATE_CONFLICT, request);
    }

    @ExceptionHandler(IdempotencyPayloadConflictException.class)
    ResponseEntity<ApiErrorResponse> handlePayloadConflict(HttpServletRequest request) {
        return reject(HttpStatus.CONFLICT, SagaErrorCode.IDEMPOTENCY_PAYLOAD_CONFLICT, request);
    }

    /**
     * Raw exceptions may hold private data, so neither the message nor the cause is logged.
     */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiErrorResponse> handleUnexpected(
            Exception exception,
            HttpServletRequest request) {
        log.error(
                "Internal disbursement confirmation failed. correlationId={} exceptionType={}",
                correlationId(request),
                exception.getClass().getName());
        return response(
                HttpStatus.INTERNAL_SERVER_ERROR, SagaErrorCode.INTERNAL_PROCESSING_ERROR, request);
    }

    private ResponseEntity<ApiErrorResponse> reject(
            HttpStatus status,
            SagaErrorCode code,
            HttpServletRequest request) {
        log.warn(
                "Internal disbursement request rejected. correlationId={} code={}",
                correlationId(request),
                code);
        return response(status, code, request);
    }

    private ResponseEntity<ApiErrorResponse> response(
            HttpStatus status,
            SagaErrorCode code,
            HttpServletRequest request) {
        return ResponseEntity.status(status)
                .body(responseFactory.create(code, correlationId(request)));
    }

    private static boolean hasCause(Throwable exception, Class<? extends Throwable> type) {
        Throwable current = exception;
        while (current != null) {
            if (type.isInstance(current)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static String correlationId(HttpServletRequest request) {
        Object value = request.getAttribute(CorrelationContext.REQUEST_ATTRIBUTE);
        return value instanceof String correlationId ? correlationId : "unknown";
    }
}
