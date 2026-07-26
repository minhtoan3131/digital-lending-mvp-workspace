package com.digitalbank.lending.bff.document.application;

import java.io.IOException;
import java.io.InputStream;

/**
 * Provides framework-independent access to document content.
 *
 * <p>The content remains stream-backed so the application layer does not
 * depend on Spring multipart types or require the whole file in memory. The
 * consumer owns and closes each stream returned by this source.</p>
 */
@FunctionalInterface
public interface DocumentContentSource {

    /**
     * Opens the document content for synchronous storage.
     *
     * @return a readable stream positioned at the start of the document
     * @throws IOException if the content cannot be opened
     */
    InputStream openStream() throws IOException;
}
