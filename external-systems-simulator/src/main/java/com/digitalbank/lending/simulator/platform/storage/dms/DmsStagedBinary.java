package com.digitalbank.lending.simulator.platform.storage.dms;

import java.nio.file.Path;

/**
 * Describes document content staged in temporary filesystem storage.
 *
 * <p>The record contains the temporary path, future provider storage key,
 * actual byte count, and checksum calculated while copying the stream. The
 * storage coordinator must either promote or discard this staged content.</p>
 */
public record DmsStagedBinary(
        Path temporaryPath,
        String storageKey,
        long sizeBytes,
        String checksumSha256
) {
}
