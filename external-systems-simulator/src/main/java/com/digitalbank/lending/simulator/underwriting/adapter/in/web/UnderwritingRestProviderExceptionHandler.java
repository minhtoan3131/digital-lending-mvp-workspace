package com.digitalbank.lending.simulator.underwriting.adapter.in.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Maps AML, CIC, and eKYC request contract failures to one safe response.
 *
 * <p>The advice is limited to the three underwriting REST provider packages.
 * It does not change the error contract of CRM, Core, or DMS.</p>
 */
@RestControllerAdvice(basePackages = {
        "com.digitalbank.lending.simulator.aml",
        "com.digitalbank.lending.simulator.cic",
        "com.digitalbank.lending.simulator.ekyc"
})
public class UnderwritingRestProviderExceptionHandler {

    @ExceptionHandler({
            UnderwritingProviderRequestException.class,
            HttpMessageNotReadableException.class,
            MissingRequestHeaderException.class,
            MethodArgumentTypeMismatchException.class
    })
    ResponseEntity<UnderwritingProviderErrorResponse> handleInvalidRequest() {
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(UnderwritingProviderErrorResponse.invalidRequest());
    }
}

