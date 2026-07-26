package com.digitalbank.lending.simulator.platform.runtime;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Binds and validates runtime configuration required by the Simulator.
 *
 * <p>The DMS storage root is bound as text and converted explicitly to a
 * {@link Path}. This avoids implicit Spring {@code PathEditor} resource
 * resolution and allows a normal filesystem-relative path to be used.</p>
 */
@ConfigurationProperties(prefix = "digital-lending.simulator")
public record SimulatorRuntimeProperties(
        Keycloak keycloak,
        Database database,
        Dms dms
) {

    public void validate() {
        requireNonNull(
                keycloak,
                "digital-lending.simulator.keycloak"
        );
        requireNonNull(
                database,
                "digital-lending.simulator.database"
        );
        requireNonNull(
                dms,
                "digital-lending.simulator.dms"
        );

        requireNonBlank(
                keycloak.issuerUri(),
                "digital-lending.simulator.keycloak.issuer-uri"
        );
        requireNonBlank(
                keycloak.audience(),
                "digital-lending.simulator.keycloak.audience"
        );

        requireNonBlank(
                database.url(),
                "digital-lending.simulator.database.url"
        );
        requireNonBlank(
                database.username(),
                "digital-lending.simulator.database.username"
        );
        requireNonBlank(
                database.password(),
                "digital-lending.simulator.database.password"
        );

        requireNonBlank(
                dms.storageRoot(),
                "digital-lending.simulator.dms.storage-root"
        );
    }

    public record Keycloak(
            String issuerUri,
            String audience
    ) {
    }

    public record Database(
            String url,
            String username,
            String password
    ) {
    }

    public record Dms(String storageRoot) {

        /**
         * Resolves the configured filesystem path against the Java process working
         * directory.
         *
         * <p>For the standard startup script, the Simulator working directory is the
         * {@code external-systems-simulator} module. Therefore
         * {@code ../.local/dms-binary} resolves to the workspace-local DMS directory.</p>
         *
         * @return an absolute normalized filesystem path
         */
        public Path resolvedStorageRoot() {
            return Path.of(storageRoot)
                    .toAbsolutePath()
                    .normalize();
        }
    }

    private static void requireNonBlank(
            String value,
            String propertyName
    ) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    "Missing required runtime property: "
                            + propertyName
            );
        }
    }

    private static void requireNonNull(
            Object value,
            String propertyName
    ) {
        if (value == null) {
            throw new IllegalStateException(
                    "Missing required runtime property group: "
                            + propertyName
            );
        }
    }
}