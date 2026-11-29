package com.digitalbank.lending.simulator.core;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Turns request contract failures of the core transaction endpoints into one {@code 400}
 * response.
 *
 * <p>It applies only to {@link CoreDisbursementController}. The balance endpoint keeps its own
 * error behavior.</p>
 */
@RestControllerAdvice(assignableTypes = CoreDisbursementController.class)
public class CoreDisbursementExceptionHandler {

    @ExceptionHandler({
            CoreProviderRequestException.class,
            HttpMessageNotReadableException.class,
            MissingRequestHeaderException.class,
            MethodArgumentTypeMismatchException.class
    })
    ResponseEntity<CoreProviderErrorResponse> handleInvalidRequest() {
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(CoreProviderErrorResponse.invalidRequest());
    }
}
