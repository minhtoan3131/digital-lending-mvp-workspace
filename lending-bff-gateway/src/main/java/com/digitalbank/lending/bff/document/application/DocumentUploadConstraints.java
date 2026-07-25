package com.digitalbank.lending.bff.document.application;

import java.util.Set;

/**
 * Defines the public upload limits owned by the BFF.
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

    public static boolean isAllowedContentType(String contentType) {
        return ALLOWED_CONTENT_TYPES.contains(contentType);
    }
}
