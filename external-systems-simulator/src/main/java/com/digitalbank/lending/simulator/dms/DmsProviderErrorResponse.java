package com.digitalbank.lending.simulator.dms;

/**
 * Safe error envelope of the DMS upload endpoint.
 */
public record DmsProviderErrorResponse(
        ErrorDetail error
) {

    static DmsProviderErrorResponse of(
            String code,
            String message
    ) {
        return new DmsProviderErrorResponse(
                new ErrorDetail(code, message)
        );
    }

    public record ErrorDetail(
            String code,
            String message
    ) {
    }
}
