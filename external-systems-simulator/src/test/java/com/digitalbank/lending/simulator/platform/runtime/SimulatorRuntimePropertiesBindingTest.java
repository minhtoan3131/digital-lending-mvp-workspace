package com.digitalbank.lending.simulator.platform.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class SimulatorRuntimePropertiesBindingTest {

    @Test
    void bind_ShouldResolveStorageRoot_WhenPathIsRelative() {
        var source = new MapConfigurationPropertySource(
                Map.of(
                        "digital-lending.simulator.keycloak.issuer-uri",
                        "http://localhost/realms/test",
                        "digital-lending.simulator.keycloak.audience",
                        "external-systems-simulator",
                        "digital-lending.simulator.database.url",
                        "jdbc:postgresql://localhost/test",
                        "digital-lending.simulator.database.username",
                        "test-user",
                        "digital-lending.simulator.database.password",
                        "test-password",
                        "digital-lending.simulator.dms.storage-root",
                        "../.local/dms-binary"
                )
        );

        SimulatorRuntimeProperties properties =
                new Binder(source)
                        .bind(
                                "digital-lending.simulator",
                                Bindable.of(
                                        SimulatorRuntimeProperties.class
                                )
                        )
                        .orElseThrow(() ->
                                new IllegalStateException(
                                        "Simulator runtime properties were not bound"
                                )
                        );

        assertThat(properties.dms().storageRoot())
                .isEqualTo("../.local/dms-binary");

        assertThat(properties.dms().resolvedStorageRoot())
                .isEqualTo(
                        Path.of("../.local/dms-binary")
                                .toAbsolutePath()
                                .normalize()
                );
    }
}