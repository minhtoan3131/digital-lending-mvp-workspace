package com.digitalbank.lending.simulator.platform.runtime;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Validates required Simulator runtime settings during application startup.
 *
 * <p>The validator prepares the configured DMS storage root and stops startup
 * when the path cannot be created, is not a directory, or is not writable.
 * This prevents the upload endpoint from accepting traffic with unusable
 * binary storage.</p>
 */
@Component
final class SimulatorRuntimeConfigurationValidator implements ApplicationRunner {

    private final SimulatorRuntimeProperties properties;

    SimulatorRuntimeConfigurationValidator(SimulatorRuntimeProperties properties) {
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        properties.validate();
        prepareDmsStorageRoot(
                properties.dms().resolvedStorageRoot()
        );
    }

    static void prepareDmsStorageRoot(Path configuredRoot) {
        Path storageRoot = configuredRoot.toAbsolutePath().normalize();

        try {
            Files.createDirectories(storageRoot);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not prepare DMS storage root", exception);
        }

        if (!Files.isDirectory(storageRoot)) {
            throw new IllegalStateException("DMS storage root must be a directory");
        }

        if (!Files.isWritable(storageRoot)) {
            throw new IllegalStateException("DMS storage root must be writable");
        }
    }
}
