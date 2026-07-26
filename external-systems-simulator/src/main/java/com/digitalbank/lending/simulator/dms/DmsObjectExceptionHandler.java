package com.digitalbank.lending.simulator.dms;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;


/**
 * Maps DMS upload failures to the provider error contract.
 *
 * <p>The handler returns stable error codes and safe messages without exposing
 * exception details, storage paths, multipart content, or database information.</p>
 */
@RestControllerAdvice(assignableTypes = DmsObjectController.class)
public class DmsObjectExceptionHandler {

    private static final Logger log =
            LoggerFactory.getLogger(DmsObjectExceptionHandler.class);

    @ExceptionHandler(DmsProviderRequestException.class)
    ResponseEntity<DmsProviderErrorResponse> handleRequestError(
            DmsProviderRequestException exception
    ) {
        return response(
                exception.status(),
                exception.code(),
                exception.getMessage()
        );
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<DmsProviderErrorResponse> handleMaximumUploadSize() {
        return response(
                HttpStatus.PAYLOAD_TOO_LARGE,
                "DOCUMENT_TOO_LARGE",
                "The document exceeds the allowed size"
        );
    }

    @ExceptionHandler({
            MissingServletRequestPartException.class,
            ServletRequestBindingException.class,
            MethodArgumentTypeMismatchException.class,
            MultipartException.class
    })
    ResponseEntity<DmsProviderErrorResponse> handleInvalidRequest() {
        return response(
                HttpStatus.BAD_REQUEST,
                "REQUEST_VALIDATION_FAILED",
                "The request is invalid"
        );
    }

    @ExceptionHandler(DmsStorageException.class)
    ResponseEntity<DmsProviderErrorResponse> handleStorageFailure() {
        return response(
                HttpStatus.SERVICE_UNAVAILABLE,
                "SERVICE_TEMPORARILY_UNAVAILABLE",
                "The storage service is temporarily unavailable"
        );
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<DmsProviderErrorResponse> handleUnexpectedFailure(
            Exception exception
    ) {
        log.error(
                "Unexpected DMS upload failure. exceptionType={}",
                exception.getClass().getSimpleName()
        );

        return response(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_PROCESSING_ERROR",
                "The request could not be processed"
        );
    }

    private static ResponseEntity<DmsProviderErrorResponse> response(
            HttpStatus status,
            String code,
            String message
    ) {
        return ResponseEntity
                .status(status)
                .body(DmsProviderErrorResponse.of(code, message));
    }
}
