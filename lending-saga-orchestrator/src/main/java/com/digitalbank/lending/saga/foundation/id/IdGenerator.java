package com.digitalbank.lending.saga.foundation.id;

import java.util.UUID;

/**
 * Generates IDs for Saga records. Use it instead of calling {@link UUID#randomUUID()}, so tests
 * can use a fixed generator.
 */
public interface IdGenerator {

    UUID newId();
}