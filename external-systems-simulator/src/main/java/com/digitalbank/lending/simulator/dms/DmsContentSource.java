package com.digitalbank.lending.simulator.dms;

import java.io.IOException;
import java.io.InputStream;

/**
 * Opens document content for the synchronous DMS storage operation.
 *
 * <p>The caller reads the content as a stream and closes the returned stream.
 * Implementations must keep the content available until the current storage
 * operation finishes.</p>
 */
@FunctionalInterface
public interface DmsContentSource {

    /**
     * Opens the document content stream.
     *
     * @return a readable document stream
     * @throws IOException when the content stream cannot be opened
     */
    InputStream openStream() throws IOException;
}
