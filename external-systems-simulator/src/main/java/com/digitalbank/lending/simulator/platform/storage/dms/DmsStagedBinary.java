package com.digitalbank.lending.simulator.platform.storage.dms;

import java.nio.file.Path;

public record DmsStagedBinary(
        Path temporaryPath,
        String storageKey,
        long sizeBytes,
        String checksumSha256
) {
}
