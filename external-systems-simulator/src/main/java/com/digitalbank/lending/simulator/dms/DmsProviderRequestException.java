package com.digitalbank.lending.simulator.dms;

import org.springframework.http.HttpStatus;

final class DmsProviderRequestException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    private DmsProviderRequestException(
            HttpStatus status,
            String code,
            String message
    ) {
        super(message);
        this.status = status;
        this.code = code;
    }

    static DmsProviderRequestException invalidRequest() {
        return new DmsProviderRequestException(
                HttpStatus.BAD_REQUEST,
                "REQUEST_VALIDATION_FAILED",
                "The request is invalid"
        );
    }

    static DmsProviderRequestException documentTooLarge() {
        return new DmsProviderRequestException(
                HttpStatus.PAYLOAD_TOO_LARGE,
                "DOCUMENT_TOO_LARGE",
                "The document exceeds the allowed size"
        );
    }

    static DmsProviderRequestException unsupportedContentType() {
        return new DmsProviderRequestException(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "DOCUMENT_TYPE_NOT_SUPPORTED",
                "The document content type is not supported"
        );
    }

    HttpStatus status() {
        return status;
    }

    String code() {
        return code;
    }
}
