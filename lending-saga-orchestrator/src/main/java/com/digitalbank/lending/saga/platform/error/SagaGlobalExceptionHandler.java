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

    public SagaGlobalExceptionHandler(
            SagaApiErrorResponseFactory responseFactory,
            SensitiveValueMasker masker
    ) {
        this.responseFactory = responseFactory;
        this.masker = masker;
    }

    /**
     * Maps {@link IllegalArgumentException} to HTTP 400. The raw message is only logged, after
     * masking.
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
     * Returns HTTP 500 with no SQL or database detail.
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
     * The last safety net. Returns a safe HTTP 500.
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
     * Uses the request attribute, then the thread-local context, then {@code unknown}.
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