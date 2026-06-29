package com.digitalbank.lending.bff.platform.error;

import com.digitalbank.lending.bff.platform.correlation.CorrelationIdResolver;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenUnavailableException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
final class BffGlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(BffGlobalExceptionHandler.class);

    private final Clock clock;

    BffGlobalExceptionHandler(Clock clock) {
        this.clock = clock;
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MethodArgumentNotValidException.class,
            MissingRequestHeaderException.class,
            IllegalArgumentException.class
    })
    ResponseEntity<ApiErrorResponse> handleInvalidRequest(Exception exception, HttpServletRequest request) {
        String correlationId = CorrelationIdResolver.from(request);

        log.warn("Invalid BFF request rejected. errorType={}", exception.getClass().getSimpleName());

        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiErrorResponse.of(
                        BffErrorCode.INVALID_REQUEST.name(),
                        "Invalid request",
                        false,
                        List.of(),
                        correlationId,
                        Instant.now(clock)
                ));
    }

    @ExceptionHandler(ServiceTokenUnavailableException.class)
    ResponseEntity<ApiErrorResponse> handleServiceTokenUnavailable(
            ServiceTokenUnavailableException exception,
            HttpServletRequest request
    ) {
        String correlationId = CorrelationIdResolver.from(request);

        log.warn("BFF service token is unavailable. target={}", exception.target());

        return ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiErrorResponse.of(
                        BffErrorCode.DOWNSTREAM_UNAVAILABLE.name(),
                        "The system cannot connect to the server right now",
                        true,
                        List.of(),
                        correlationId,
                        Instant.now(clock)
                ));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiErrorResponse> handleUnexpected(Exception exception, HttpServletRequest request) {
        String correlationId = CorrelationIdResolver.from(request);

        log.error("Unexpected BFF error. errorType={}", exception.getClass().getSimpleName());

        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiErrorResponse.of(
                        BffErrorCode.INTERNAL_ERROR.name(),
                        "The system is temporarily unable to process the request",
                        true,
                        List.of(),
                        correlationId,
                        Instant.now(clock)
                ));
    }
}