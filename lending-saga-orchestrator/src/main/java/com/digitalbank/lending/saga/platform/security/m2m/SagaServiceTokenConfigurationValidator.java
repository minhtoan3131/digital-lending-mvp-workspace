package com.digitalbank.lending.saga.platform.security.m2m;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Validates Machine-to-Machine (M2M) service token properties during application startup.
 *
 * <p><b>Fail-Fast Protection:</b> Implements {@link ApplicationRunner} to run validation checks
 * before background workers process tasks. If any required token settings (such as connect/read
 * timeouts or provider OAuth scopes) are missing or invalid, application startup fails immediately
 * to prevent runtime authentication failures.</p>
 */
@Component
final class SagaServiceTokenConfigurationValidator implements ApplicationRunner {

    private final SagaServiceTokenProperties properties;

    SagaServiceTokenConfigurationValidator(SagaServiceTokenProperties properties) {
        this.properties = properties;
    }

    /**
     * Executes configuration validation when the Spring Boot application starts.
     *
     * @param args Command-line arguments passed to the application.
     * @throws IllegalStateException if any required M2M token property is missing or invalid.
     */
    @Override
    public void run(ApplicationArguments args) {
        properties.validate();
    }
}