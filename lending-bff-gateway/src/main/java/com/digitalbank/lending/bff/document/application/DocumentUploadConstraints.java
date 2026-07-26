package com.digitalbank.lending.bff.document.application;

import java.util.Set;

/**
 * Defines the public document upload limits owned by the BFF.
 *
 * <p>The allowed media types validate the declared multipart content type.
 * Binary content is still streamed to DMS, which enforces the byte limit while
 * storing the document.</p>
 */
public final class DocumentUploadConstraints {

    public static final long MAX_FILE_SIZE_BYTES = 10L * 1024L * 1024L;

    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "application/pdf",
            "image/jpeg",
            "image/png"
    );

    private DocumentUploadConstraints() {
    }

    /**
     * Checks whether a normalized declared media type is accepted.
     *
     * @param contentType media type in {@code type/subtype} form
     * @return {@code true} when the public upload contract accepts the type
     */
    public static boolean isAllowedContentType(String contentType) {
        return ALLOWED_CONTENT_TYPES.contains(contentType);
    }
}
