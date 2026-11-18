package com.digitalbank.lending.bff.document.application;

import java.io.IOException;
import java.io.InputStream;

/**
 * Gives access to document content without Spring types. The content is a stream, so the whole file
 * is
 * not in memory. The caller owns and closes each stream.
 */
@FunctionalInterface
public interface DocumentContentSource {

    InputStream openStream() throws IOException;
}
