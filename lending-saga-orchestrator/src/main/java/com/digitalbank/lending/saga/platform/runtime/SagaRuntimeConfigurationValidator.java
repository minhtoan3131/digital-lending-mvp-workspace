package com.digitalbank.lending.saga.platform.runtime;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
final class SagaRuntimeConfigurationValidator implements ApplicationRunner {
    private final SagaRuntimeProperties properties;

    SagaRuntimeConfigurationValidator(SagaRuntimeProperties properties) {
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        properties.validate();
    }
}