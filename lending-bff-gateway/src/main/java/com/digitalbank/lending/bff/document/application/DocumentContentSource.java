package com.digitalbank.lending.bff.document.application;

import java.io.IOException;
import java.io.InputStream;

/**
 * Opens the content stream for one document upload.
 */
@FunctionalInterface
public interface DocumentContentSource {

    InputStream openStream() throws IOException;
}
