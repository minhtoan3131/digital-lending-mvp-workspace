package com.digitalbank.lending.bff.platform.runtime;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "digital-lending.bff.keycloak.issuer-uri=http://127.0.0.1:8446/realms/digital-lending-mvp",
        "digital-lending.bff.keycloak.audience=lending-bff-gateway",
        "digital-lending.bff.keycloak.token-endpoint=http://127.0.0.1:8446/realms/digital-lending-mvp/protocol/openid-connect/token",
        "digital-lending.bff.service-client.client-id=lending-bff-gateway",
        "digital-lending.bff.service-client.client-secret=test-secret",
        "digital-lending.bff.downstream.saga-base-url=http://127.0.0.1:8081",
        "digital-lending.bff.downstream.simulator-base-url=http://127.0.0.1:8082"
})
class BffRuntimeConfigurationTest {
    @Test
    void contextLoadsWithRuntimeConfiguration() {
    }
}