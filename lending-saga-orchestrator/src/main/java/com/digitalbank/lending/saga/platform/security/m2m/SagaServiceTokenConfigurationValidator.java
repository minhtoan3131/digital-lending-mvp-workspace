package com.digitalbank.lending.saga.platform.security.m2m;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Validates service token settings at startup. Startup fails when a timeout or provider scope
 * is missing or invalid.
 */
@Component
final class SagaServiceTokenConfigurationValidator implements ApplicationRunner {

    private final SagaServiceTokenProperties properties;

    SagaServiceTokenConfigurationValidator(SagaServiceTokenProperties properties) {
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        properties.validate();
    }
}