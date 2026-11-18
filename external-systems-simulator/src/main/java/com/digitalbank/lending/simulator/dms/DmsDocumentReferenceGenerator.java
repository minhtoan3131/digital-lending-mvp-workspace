package com.digitalbank.lending.simulator.dms;

/**
 * Generates opaque references for DMS metadata and binary keys.
 */
public interface DmsDocumentReferenceGenerator {

    /**
     * Returns a unique reference of at most 64 safe characters.
     */
    String nextReference();
}
