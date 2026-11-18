package com.digitalbank.lending.simulator.underwriting.adapter.in.web;

/**
 * Safe error envelope shared by the underwriting REST provider endpoints.
 */
public record UnderwritingProviderErrorResponse(ErrorDetail error) {

    public static UnderwritingProviderErrorResponse invalidRequest() {
        return new UnderwritingProviderErrorResponse(
                new ErrorDetail("REQUEST_VALIDATION_FAILED", "The request is invalid")
        );
    }

    public record ErrorDetail(String code, String message) {
    }
}

