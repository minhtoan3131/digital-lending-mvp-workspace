package com.digitalbank.lending.simulator.dms;

/**
 * Generates opaque provider references used for DMS metadata and binary keys.
 */
public interface DmsDocumentReferenceGenerator {

    /**
     * Generates the next safe provider reference.
     *
     * @return a unique reference containing at most 64 safe characters
     */
    String nextReference();
}
