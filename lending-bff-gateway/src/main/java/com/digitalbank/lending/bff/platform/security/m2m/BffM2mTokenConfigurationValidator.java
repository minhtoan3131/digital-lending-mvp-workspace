package com.digitalbank.lending.bff.platform.security.m2m;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Stops the BFF at startup when the M2M token settings are missing or invalid.
 */

@Component
final class BffM2mTokenConfigurationValidator implements ApplicationRunner {

    private final BffM2mTokenProperties properties;

    BffM2mTokenConfigurationValidator(BffM2mTokenProperties properties) {
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        properties.validate();
    }
}