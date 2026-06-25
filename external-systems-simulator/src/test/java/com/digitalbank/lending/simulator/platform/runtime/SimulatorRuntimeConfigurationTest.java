package com.digitalbank.lending.simulator.platform.runtime;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "digital-lending.simulator.keycloak.issuer-uri=http://127.0.0.1:8446/realms/digital-lending-mvp",
        "digital-lending.simulator.keycloak.audience=external-systems-simulator",

        "digital-lending.simulator.database.url=jdbc:postgresql://127.0.0.1:5432/simulator_db",
        "digital-lending.simulator.database.username=simulator_user",
        "digital-lending.simulator.database.password=test-password"
})
class SimulatorRuntimeConfigurationTest {

    @Test
    void contextLoadsWithRuntimeConfiguration() {
    }
}