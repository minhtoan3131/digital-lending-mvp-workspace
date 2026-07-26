package com.digitalbank.lending.bff.platform.error;

import com.digitalbank.lending.bff.document.adapter.in.web.DocumentUploadRequestException;
import com.digitalbank.lending.bff.document.application.DocumentStorageTimeoutException;
import com.digitalbank.lending.bff.document.application.DocumentStorageUnavailableException;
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
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import static com.digitalbank.lending.bff.document.adapter.in.web.DocumentUploadRequestException.Reason.UNKNOWN_FIELD;
import static com.digitalbank.lending.bff.document.adapter.in.web.DocumentUploadRequestException.Reason.UNSUPPORTED_CONTENT_TYPE;
import static com.digitalbank.lending.bff.platform.error.BffErrorCode.DOCUMENT_TOO_LARGE;

/**
 * Maps BFF failures to the stable public error response contract.
 *
 * <p>Document request errors are non-retryable and map to HTTP 400, 413, or
 * 415. DMS unavailability and timeout errors are retryable and map to HTTP 503
 * and 504. Every response preserves the request correlation ID and avoids
 * exposing downstream response details.</p>
 */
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

    @ExceptionHandler(DocumentUploadRequestException.class)
    ResponseEntity<ApiErrorResponse> handleDocumentUploadRequest(
            DocumentUploadRequestException exception,
            HttpServletRequest request
    ) {
        return switch (exception.reason()) {
            case INVALID_REQUEST -> documentError(
                    HttpStatus.BAD_REQUEST,
                    BffErrorCode.REQUEST_VALIDATION_FAILED,
                    "The request is invalid",
                    request
            );
            case UNKNOWN_FIELD -> documentError(
                    HttpStatus.BAD_REQUEST,
                    BffErrorCode.REQUEST_UNKNOWN_FIELD,
                    "The request contains an unsupported field",
                    request
            );
            case DOCUMENT_TOO_LARGE -> documentError(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    DOCUMENT_TOO_LARGE,
                    "The document exceeds the allowed size",
                    request
            );
            case UNSUPPORTED_CONTENT_TYPE -> documentError(
                    HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    BffErrorCode.DOCUMENT_TYPE_NOT_SUPPORTED,
                    "The document content type is not supported",
                    request
            );
        };
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    ResponseEntity<ApiErrorResponse> handleMissingMultipartPart(
            MissingServletRequestPartException exception,
            HttpServletRequest request
    ) {
        log.warn(
                "Required BFF multipart part is missing. part={}",
                exception.getRequestPartName()
        );

        return documentError(
                HttpStatus.BAD_REQUEST,
                BffErrorCode.REQUEST_VALIDATION_FAILED,
                "The request is invalid",
                request
        );
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ApiErrorResponse> handleMaxUploadSizeExceeded(
            MaxUploadSizeExceededException exception,
            HttpServletRequest request
    ) {
        log.warn("BFF document upload exceeded the multipart limit");

        return documentError(
                HttpStatus.PAYLOAD_TOO_LARGE,
                DOCUMENT_TOO_LARGE,
                "The document exceeds the allowed size",
                request
        );
    }

    @ExceptionHandler(DocumentStorageUnavailableException.class)
    ResponseEntity<ApiErrorResponse> handleDocumentStorageUnavailable(
            DocumentStorageUnavailableException exception,
            HttpServletRequest request
    ) {
        log.warn("BFF document storage is unavailable");

        return ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiErrorResponse.of(
                        BffErrorCode
                                .SERVICE_TEMPORARILY_UNAVAILABLE
                                .name(),
                        "The service is temporarily unavailable",
                        true,
                        List.of(),
                        CorrelationIdResolver.from(request),
                        Instant.now(clock)
                ));
    }

    private ResponseEntity<ApiErrorResponse> documentError(
            HttpStatus status,
            BffErrorCode code,
            String message,
            HttpServletRequest request
    ) {
        return ResponseEntity
                .status(status)
                .body(ApiErrorResponse.of(
                        code.name(),
                        message,
                        false,
                        List.of(),
                        CorrelationIdResolver.from(request),
                        Instant.now(clock)
                ));
    }

    @ExceptionHandler(DocumentStorageTimeoutException.class)
    ResponseEntity<ApiErrorResponse> handleDocumentStorageTimeout(
            DocumentStorageTimeoutException exception,
            HttpServletRequest request
    ) {
        log.warn("BFF document storage timed out");

        return ResponseEntity
                .status(HttpStatus.GATEWAY_TIMEOUT)
                .body(ApiErrorResponse.of(
                        BffErrorCode.UPSTREAM_TIMEOUT.name(),
                        "The upstream service timed out",
                        true,
                        List.of(),
                        CorrelationIdResolver.from(request),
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