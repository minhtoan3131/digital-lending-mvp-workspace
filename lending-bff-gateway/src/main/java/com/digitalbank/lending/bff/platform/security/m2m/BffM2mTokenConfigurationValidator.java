package com.digitalbank.lending.bff.platform.security.m2m;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Checks M2M token configuration when the BFF starts.
 *
 * <p>This class runs after Spring creates and binds
 * {@link BffM2mTokenProperties}.
 *
 * <p>It calls {@code properties.validate()} to make sure the required
 * M2M token settings are present and valid.
 *
 * <p>If the configuration is missing or invalid, the application fails
 * fast at startup.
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