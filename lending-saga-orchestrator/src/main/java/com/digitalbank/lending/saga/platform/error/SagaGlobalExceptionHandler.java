package com.digitalbank.lending.saga.platform.error;

import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
import com.digitalbank.lending.saga.platform.logging.SensitiveValueMasker;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;


@RestControllerAdvice
public class SagaGlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(SagaGlobalExceptionHandler.class);

    private final SagaApiErrorResponseFactory responseFactory;
    private final SensitiveValueMasker masker;

    /**
     * Creates the global exception handler.
     *
     * @param responseFactory the factory used to create safe API error responses
     * @param masker the masker used before writing exception text to logs
     */
    public SagaGlobalExceptionHandler(
            SagaApiErrorResponseFactory responseFactory,
            SensitiveValueMasker masker
    ) {
        this.responseFactory = responseFactory;
        this.masker = masker;
    }

    /**
     * Handles invalid request errors.
     *
     * <p>This maps {@link IllegalArgumentException} to HTTP 400. The API
     * response uses a safe generic message. The raw exception message is
     * only written to logs after masking.
     *
     * @param ex the exception
     * @param request the current HTTP request
     * @return the API error response
     */
    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ApiErrorResponse> handleInvalidRequest(
            IllegalArgumentException ex,
            HttpServletRequest request
    ) {
        log.warn("Invalid request. correlationId={} message={}",
                correlationId(request),
                masker.mask(ex.getMessage()));

        return response(HttpStatus.BAD_REQUEST, SagaErrorCode.INVALID_REQUEST, request);
    }

    /**
     * Handles optimistic locking conflicts.
     *
     * <p>This maps stale concurrent updates to HTTP 409.
     *
     * @param ex the exception
     * @param request the current HTTP request
     * @return the API error response
     */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ResponseEntity<ApiErrorResponse> handleConcurrentUpdate(
            ObjectOptimisticLockingFailureException ex,
            HttpServletRequest request
    ) {
        log.warn("Concurrent update detected. correlationId={} message={}",
                correlationId(request),
                masker.mask(ex.getMessage()));

        return response(HttpStatus.CONFLICT, SagaErrorCode.CONCURRENT_UPDATE, request);
    }

    /**
     * Handles database access errors.
     *
     * <p>This maps persistence failures to HTTP 500 with a safe error body.
     * SQL details and database internals are not returned to the caller.
     *
     * @param ex the exception
     * @param request the current HTTP request
     * @return the API error response
     */
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ApiErrorResponse> handlePersistenceError(
            DataAccessException ex,
            HttpServletRequest request
    ) {
        log.error("Persistence error. correlationId={} message={}",
                correlationId(request),
                masker.mask(ex.getMessage()));

        return response(HttpStatus.INTERNAL_SERVER_ERROR, SagaErrorCode.PERSISTENCE_ERROR, request);
    }

    /**
     * Handles all other unexpected errors.
     *
     * <p>This is the last safety net. It returns a safe HTTP 500 response
     * and does not expose raw internal error details to the caller.
     *
     * @param ex the exception
     * @param request the current HTTP request
     * @return the API error response
     */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiErrorResponse> handleInternalError(
            Exception ex,
            HttpServletRequest request
    ) {
        log.error("Internal error. correlationId={} message={}",
                correlationId(request),
                masker.mask(ex.getMessage()));

        return response(HttpStatus.INTERNAL_SERVER_ERROR, SagaErrorCode.INTERNAL_ERROR, request);
    }

    /**
     * Creates a response entity with the standard error body and correlation
     * ID header.
     *
     * @param status the HTTP status to return
     * @param code the Saga error code
     * @param request the current HTTP request
     * @return the response entity
     */
    private ResponseEntity<ApiErrorResponse> response(
            HttpStatus status,
            SagaErrorCode code,
            HttpServletRequest request
    ) {
        String correlationId = correlationId(request);

        return ResponseEntity.status(status)
                .header(CorrelationContext.HEADER_NAME, correlationId)
                .body(responseFactory.create(code, correlationId));
    }

    /**
     * Reads the correlation ID for the current request.
     *
     * <p>The request attribute is the main source. The thread-local context
     * is used as a fallback. If no value is available, this method returns
     * {@code unknown}.
     *
     * @param request the current HTTP request
     * @return the correlation ID, or {@code unknown}
     */
    private String correlationId(HttpServletRequest request) {
        Object value = request.getAttribute(CorrelationContext.REQUEST_ATTRIBUTE);
        if (value instanceof String correlationId && !correlationId.isBlank()) {
            return correlationId;
        }

        String current = CorrelationContext.currentOrNull();
        if (current != null && !current.isBlank()) {
            return current;
        }

        return "unknown";
    }
}