package com.digitalbank.lending.simulator.dms;

import java.util.Set;


/**
 * Accepted file size and content types of the DMS provider contract.
 */
public final class DmsUploadConstraints {

    public static final long MAX_FILE_SIZE_BYTES = 10L * 1024 * 1024;

    public static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "application/pdf",
            "image/jpeg",
            "image/png"
    );

    private DmsUploadConstraints() {
    }

    public static boolean isAllowedContentType(String contentType) {
        return contentType != null && ALLOWED_CONTENT_TYPES.contains(contentType);
    }
}
