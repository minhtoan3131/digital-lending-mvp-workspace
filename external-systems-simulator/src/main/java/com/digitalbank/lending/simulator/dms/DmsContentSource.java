package com.digitalbank.lending.simulator.dms;

import java.io.IOException;
import java.io.InputStream;

@FunctionalInterface
public interface DmsContentSource {

    InputStream openStream() throws IOException;
}
