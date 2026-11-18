package com.digitalbank.lending.simulator.dms;

import java.io.IOException;
import java.io.InputStream;

/**
 * Opens document content for one synchronous storage operation. The caller closes the
 * stream. The content must stay available until the operation ends.
 */
@FunctionalInterface
public interface DmsContentSource {

    InputStream openStream() throws IOException;
}
