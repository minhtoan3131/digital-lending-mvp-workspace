package com.digitalbank.lending.saga.foundation.id;

import java.util.UUID;

/**
 * Generates IDs for Saga records.
 *
 * <p>Application code uses this interface instead of calling
 * {@link UUID#randomUUID()} directly.
 *
 * <p>In production, the implementation creates real UUID values.
 * In tests, this interface can be replaced with a fixed or predictable
 * generator.
 */
public interface IdGenerator {

    /**
     * Generates a new ID.
     *
     * @return a new UUID value
     */
    UUID newId();
}