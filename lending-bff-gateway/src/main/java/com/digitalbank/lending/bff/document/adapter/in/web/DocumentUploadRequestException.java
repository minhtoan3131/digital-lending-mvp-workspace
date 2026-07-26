package com.digitalbank.lending.bff.document.adapter.in.web;

/**
 * Signals that a public multipart request was rejected before storage.
 *
 * <p>The reason allows the global exception handler to select the stable
 * public status and error code without exposing parser or implementation
 * details.</p>
 */
public final class DocumentUploadRequestException extends RuntimeException {

    private final Reason reason;

    private DocumentUploadRequestException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public static DocumentUploadRequestException invalidRequest() {
        return new DocumentUploadRequestException(
                Reason.INVALID_REQUEST,
                "The document upload request is invalid"
        );
    }

    public static DocumentUploadRequestException unknownField() {
        return new DocumentUploadRequestException(
                Reason.UNKNOWN_FIELD,
                "The document upload request contains an unsupported field"
        );
    }

    public static DocumentUploadRequestException documentTooLarge() {
        return new DocumentUploadRequestException(
                Reason.DOCUMENT_TOO_LARGE,
                "The document exceeds the allowed size"
        );
    }

    public static DocumentUploadRequestException unsupportedContentType() {
        return new DocumentUploadRequestException(
                Reason.UNSUPPORTED_CONTENT_TYPE,
                "The document content type is not supported"
        );
    }

    public Reason reason() {
        return reason;
    }

    public enum Reason {
        INVALID_REQUEST,
        UNKNOWN_FIELD,
        DOCUMENT_TOO_LARGE,
        UNSUPPORTED_CONTENT_TYPE
    }
}
