package com.digitalbank.lending.simulator.platform.runtime;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
final class SimulatorRuntimeConfigurationValidator implements ApplicationRunner {
    private final SimulatorRuntimeProperties properties;

    SimulatorRuntimeConfigurationValidator(SimulatorRuntimeProperties properties) {
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        properties.validate();
    }
}