package com.digitalbank.lending.bff.document.application;

import java.util.Set;

/**
 * The public upload limits owned by the BFF. The allowed media types check the declared content
 * type.
 * DMS enforces the byte limit while it stores the content.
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
