package com.digitalbank.lending.simulator.platform.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SimulatorRuntimeConfigurationValidatorTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void prepareDmsStorageRoot_ShouldCreateDirectory_WhenRootDoesNotExist()
            throws Exception {
        Path configuredRoot = temporaryDirectory.resolve("dms-storage");

        SimulatorRuntimeConfigurationValidator.prepareDmsStorageRoot(configuredRoot);

        assertThat(configuredRoot)
                .isDirectory()
                .isWritable();
    }

    @Test
    void prepareDmsStorageRoot_ShouldRejectRoot_WhenRootIsARegularFile()
            throws Exception {
        Path configuredRoot = temporaryDirectory.resolve("not-a-directory");
        Files.writeString(configuredRoot, "not a directory");

        assertThatThrownBy(() ->
                SimulatorRuntimeConfigurationValidator.prepareDmsStorageRoot(configuredRoot)
        )
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Could not prepare DMS storage root");
    }
}
