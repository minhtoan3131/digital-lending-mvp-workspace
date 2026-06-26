package com.digitalbank.lending.bff.platform.security;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Primary;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.beans.factory.annotation.Autowired;

@SpringBootTest(properties = {
        "digital-lending.bff.keycloak.issuer-uri=http://127.0.0.1:8446/realms/digital-lending-mvp",
        "digital-lending.bff.keycloak.audience=lending-bff-gateway",
        "digital-lending.bff.keycloak.token-endpoint=http://127.0.0.1:8446/realms/digital-lending-mvp/protocol/openid-connect/token",
        "digital-lending.bff.service-client.client-id=lending-bff-gateway",
        "digital-lending.bff.service-client.client-secret=test-secret",
        "digital-lending.bff.downstream.saga-base-url=http://127.0.0.1:8081",
        "digital-lending.bff.downstream.simulator-base-url=http://127.0.0.1:8082"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BffSecurityFoundationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void actuatorHealthDoesNotRequireToken() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
    }

    @Test
    void customerContextRequiresToken() throws Exception {
        mockMvc.perform(get("/api/v1/_security/customer-context"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void customerContextRejectsTokenWithoutRequiredScope() throws Exception {
        mockMvc.perform(get("/api/v1/_security/customer-context")
                        .with(jwt().jwt(jwt -> jwt
                                        .issuer("http://127.0.0.1:8446/realms/digital-lending-mvp")
                                        .audience(List.of("lending-bff-gateway"))
                                        .subject("customer-user-001")
                                        .claim("cifCode", "CIF000001")
                                        .claim("scope", "lending.application.submit")
                                        .issuedAt(Instant.now())
                                        .expiresAt(Instant.now().plusSeconds(300))
                                )
                                .authorities(new SimpleGrantedAuthority("SCOPE_lending.application.submit"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerContextReturnsMaskedCustomerContextWhenTokenHasRequiredScope() throws Exception {
        mockMvc.perform(get("/api/v1/_security/customer-context")
                        .header("X-Correlation-ID", "c84a0ace-73df-4e8a-917d-e07d993c5508")
                        .with(jwt().jwt(jwt -> jwt
                                        .issuer("http://127.0.0.1:8446/realms/digital-lending-mvp")
                                        .audience(List.of("lending-bff-gateway"))
                                        .subject("customer-user-001")
                                        .claim("cifCode", "CIF000001")
                                        .claim("scope", "lending.dashboard.read lending.application.submit")
                                        .issuedAt(Instant.now())
                                        .expiresAt(Instant.now().plusSeconds(300))
                                )
                                .authorities(
                                        new SimpleGrantedAuthority("SCOPE_lending.dashboard.read"),
                                        new SimpleGrantedAuthority("SCOPE_lending.application.submit")
                                )))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("customer-user-001"))
                .andExpect(jsonPath("$.cifCodeMasked").value("CIF****01"))
                .andExpect(jsonPath("$.correlationId").value("c84a0ace-73df-4e8a-917d-e07d993c5508"))
                .andExpect(content().string(not(containsString("Bearer"))))
                .andExpect(content().string(not(containsString("eyJ"))));
    }

    @TestConfiguration
    static class TestJwtDecoderConfiguration {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return token -> {
                throw new UnsupportedOperationException("MockMvc jwt() should provide the authentication directly");
            };
        }
    }
}