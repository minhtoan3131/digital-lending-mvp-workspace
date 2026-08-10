package com.digitalbank.lending.saga.underwriting.adapter.out.simulator;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Fails startup when provider timeout settings are invalid.
 */
@Component
final class UnderwritingProviderConfigurationValidator implements ApplicationRunner {

    private final UnderwritingProviderProperties properties;

    UnderwritingProviderConfigurationValidator(UnderwritingProviderProperties properties) {
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        properties.validate();
    }
}

