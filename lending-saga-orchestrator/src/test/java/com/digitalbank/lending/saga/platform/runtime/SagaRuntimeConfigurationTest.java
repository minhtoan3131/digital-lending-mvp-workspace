package com.digitalbank.lending.saga.platform.runtime;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "digital-lending.saga.keycloak.issuer-uri=http://127.0.0.1:8446/realms/digital-lending-mvp",
        "digital-lending.saga.keycloak.token-endpoint=http://127.0.0.1:8446/realms/digital-lending-mvp/protocol/openid-connect/token",
        "digital-lending.saga.keycloak.service-audience=lending-saga-orchestrator",
        "digital-lending.saga.keycloak.operator-audience=lending-saga-orchestrator",

        "digital-lending.saga.service-client.client-id=lending-saga-orchestrator",
        "digital-lending.saga.service-client.client-secret=test-secret",

        "digital-lending.saga.database.url=jdbc:postgresql://127.0.0.1:5432/saga_db",
        "digital-lending.saga.database.username=saga_user",
        "digital-lending.saga.database.password=test-password",

        "digital-lending.saga.downstream.simulator-base-url=http://127.0.0.1:8082"
})
class SagaRuntimeConfigurationTest {

    @Test
    void contextLoadsWithRuntimeConfiguration() {
    }
}