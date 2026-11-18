package com.digitalbank.lending.bff.platform.runtime;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Stops the BFF at startup when the runtime properties are invalid.
 */
@Component
final class BffRuntimeConfigurationValidator implements ApplicationRunner {
    private final BffRuntimeProperties properties;

    BffRuntimeConfigurationValidator(BffRuntimeProperties properties) {
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        properties.validate();
    }
}