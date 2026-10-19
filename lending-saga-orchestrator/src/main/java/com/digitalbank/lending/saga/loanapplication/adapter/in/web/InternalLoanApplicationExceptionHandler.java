package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import com.digitalbank.lending.saga.audit.api.SecurityAuditPersistenceException;
import com.digitalbank.lending.saga.loanapplication.api.ApplicationStateConflictException;
import com.digitalbank.lending.saga.loanapplication.api.ConcurrentLoanApplicationUpdateException;
import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationUnavailableException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationNotFoundException;
import com.digitalbank.lending.saga.loanapplication.api.OtpVerificationFailedException;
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
 * Maps read/sign failures to the stable internal error contract.
 *
 * <p>The advice is limited to the new controller. Error responses contain
 * safe dictionary messages and empty details. Logs contain only an error
 * classification and correlation ID, never exception text or request data.</p>
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = InternalLoanApplicationController.class)
final class InternalLoanApplicationExceptionHandler {

    private static final Logger log =
            LoggerFactory.getLogger(InternalLoanApplicationExceptionHandler.class);

    private final SagaApiErrorResponseFactory responseFactory;

    InternalLoanApplicationExceptionHandler(SagaApiErrorResponseFactory responseFactory) {
        this.responseFactory = responseFactory;
    }

    @ExceptionHandler({
            InternalLoanApplicationRequestException.class,
            MissingRequestHeaderException.class,
            MethodArgumentNotValidException.class
    })
    ResponseEntity<ApiErrorResponse> handleValidation(HttpServletRequest request) {
        return response(HttpStatus.BAD_REQUEST, SagaErrorCode.REQUEST_VALIDATION_FAILED, request);
    }

    /**
     * Classifies JSON failures without reading a parser's raw message.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiErrorResponse> handleUnreadableBody(
            HttpMessageNotReadableException exception,
            HttpServletRequest request) {
        SagaErrorCode code = hasCause(exception, UnrecognizedPropertyException.class)
                ? SagaErrorCode.REQUEST_UNKNOWN_FIELD
                : SagaErrorCode.REQUEST_VALIDATION_FAILED;
        return response(HttpStatus.BAD_REQUEST, code, request);
    }

    /** Preserves HTTP 415 when a caller sends a non-JSON body. */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ApiErrorResponse> handleUnsupportedMedia(HttpServletRequest request) {
        return response(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                SagaErrorCode.REQUEST_VALIDATION_FAILED,
                request);
    }

    @ExceptionHandler(LoanApplicationNotFoundException.class)
    ResponseEntity<ApiErrorResponse> handleNotFound(HttpServletRequest request) {
        return response(HttpStatus.NOT_FOUND, SagaErrorCode.RESOURCE_NOT_FOUND, request);
    }

    @ExceptionHandler(ApplicationStateConflictException.class)
    ResponseEntity<ApiErrorResponse> handleStateConflict(HttpServletRequest request) {
        return response(HttpStatus.CONFLICT, SagaErrorCode.APPLICATION_STATE_CONFLICT, request);
    }

    @ExceptionHandler(ConcurrentLoanApplicationUpdateException.class)
    ResponseEntity<ApiErrorResponse> handleConcurrentUpdate(HttpServletRequest request) {
        return response(HttpStatus.CONFLICT, SagaErrorCode.CONCURRENT_UPDATE_CONFLICT, request);
    }

    @ExceptionHandler(OtpVerificationFailedException.class)
    ResponseEntity<ApiErrorResponse> handleOtpFailure(HttpServletRequest request) {
        return response(
                HttpStatus.UNPROCESSABLE_ENTITY, SagaErrorCode.OTP_VERIFICATION_FAILED, request);
    }

    @ExceptionHandler(ContractOtpVerificationUnavailableException.class)
    ResponseEntity<ApiErrorResponse> handleOtpUnavailable(HttpServletRequest request) {
        return response(
                HttpStatus.SERVICE_UNAVAILABLE,
                SagaErrorCode.SERVICE_TEMPORARILY_UNAVAILABLE,
                request);
    }

    /**
     * Maps required-audit failure without exposing its persistence cause.
     */
    @ExceptionHandler(SecurityAuditPersistenceException.class)
    ResponseEntity<ApiErrorResponse> handleAuditPersistenceFailure(
            HttpServletRequest request) {
        log.error(
                "Required security audit failed. correlationId={}",
                correlationId(request));
        return response(
                HttpStatus.INTERNAL_SERVER_ERROR,
                SagaErrorCode.INTERNAL_PROCESSING_ERROR,
                request);
    }

    /**
     * Stops other unexpected failures from reaching the foundation message logger.
     *
     * <p>Raw persistence and application exceptions may contain private data.
     * They are neither attached to this log statement nor returned as details.</p>
     */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiErrorResponse> handleUnexpected(HttpServletRequest request) {
        log.error("Internal loan application failure. correlationId={}", correlationId(request));
        return response(
                HttpStatus.INTERNAL_SERVER_ERROR, SagaErrorCode.INTERNAL_PROCESSING_ERROR, request);
    }

    private ResponseEntity<ApiErrorResponse> response(
            HttpStatus status,
            SagaErrorCode code,
            HttpServletRequest request) {
        String correlationId = correlationId(request);
        // The filter already writes the response header. Keep the same ID in error metadata.
        return ResponseEntity.status(status)
                .body(responseFactory.create(code, correlationId));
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
