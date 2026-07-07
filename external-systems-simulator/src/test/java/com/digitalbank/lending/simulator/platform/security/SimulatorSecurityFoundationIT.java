package com.digitalbank.lending.simulator.platform.security;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.platform.security.diagnostic.SimulatorServiceContextResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Integration tests for the Simulator security foundation.
 *
 * <p>These tests prove that the Simulator REST security boundary is active.
 *
 * <p>The tests check public health access, protected diagnostic access, and
 * common negative cases.
 *
 * <p>The diagnostic endpoint is only used to prove security behavior. It is not
 * a provider API and it is not an admin API.
 *
 * <p>These tests must not call real Keycloak. They use test JWT values created
 * by Spring Security test support.
 */
@AutoConfigureMockMvc
class SimulatorSecurityFoundationIT extends AbstractSimulatorSpringBootIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void healthEndpoint_ShouldReturnOk_WhenRequestIsAnonymous() throws Exception {
        var mvcResult = mockMvc.perform(get("/actuator/health"))
                .andReturn();

        assertThat(mvcResult.getResponse().getStatus()).isEqualTo(HttpStatus.OK.value());
    }

    @Test
    void serviceContext_ShouldReturnUnauthorized_WhenTokenIsMissing() throws Exception {
        var mvcResult = mockMvc.perform(get("/simulator/v1/_security/service-context"))
                .andReturn();

        assertThat(mvcResult.getResponse().getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
    }

    @Test
    void serviceContext_ShouldReturnServiceContext_WhenBffServiceTokenIsValid() throws Exception {
        var mvcResult = mockMvc.perform(get("/simulator/v1/_security/service-context")
                        .with(jwt().jwt(SimulatorSecurityFoundationIT::bffServiceJwt)))
                .andReturn();

        var response = mvcResult.getResponse();
        String responseContent = response.getContentAsString();
        SimulatorServiceContextResponse contextResponse =
                objectMapper.readValue(responseContent, SimulatorServiceContextResponse.class);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(responseContent).doesNotContain("Bearer", "eyJ");

        assertThat(contextResponse.authorizedParty()).isEqualTo("lending-bff-gateway");
        assertThat(contextResponse.scopes()).containsExactly("simulator.crm.read");
        assertThat(contextResponse.restSecurityReady()).isTrue();
        assertThat(contextResponse.grpcSecurityPrepared()).isTrue();
    }

    @Test
    void serviceContext_ShouldReturnServiceContext_WhenSagaServiceTokenIsValid() throws Exception {
        var mvcResult = mockMvc.perform(get("/simulator/v1/_security/service-context")
                        .with(jwt().jwt(SimulatorSecurityFoundationIT::sagaServiceJwt)))
                .andReturn();

        var response = mvcResult.getResponse();
        String responseContent = response.getContentAsString();
        SimulatorServiceContextResponse contextResponse =
                objectMapper.readValue(responseContent, SimulatorServiceContextResponse.class);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(contextResponse.authorizedParty()).isEqualTo("lending-saga-orchestrator");
        assertThat(contextResponse.scopes()).containsExactly("simulator.aml.invoke");
    }

    @Test
    void serviceContext_ShouldReturnForbidden_WhenTokenIsCustomerToken() throws Exception {
        var mvcResult = mockMvc.perform(get("/simulator/v1/_security/service-context")
                        .with(jwt().jwt(SimulatorSecurityFoundationIT::customerLikeJwt)))
                .andReturn();

        assertThat(mvcResult.getResponse().getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void serviceContext_ShouldReturnForbidden_WhenServiceTokenHasNoSimulatorScope() throws Exception {
        var mvcResult = mockMvc.perform(get("/simulator/v1/_security/service-context")
                        .with(jwt().jwt(SimulatorSecurityFoundationIT::serviceJwtWithoutSimulatorScope)))
                .andReturn();

        assertThat(mvcResult.getResponse().getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void serviceContext_ShouldReturnForbidden_WhenAuthorizedPartyIsNotTrusted() throws Exception {
        var mvcResult = mockMvc.perform(get("/simulator/v1/_security/service-context")
                        .with(jwt().jwt(SimulatorSecurityFoundationIT::untrustedServiceJwt)))
                .andReturn();

        assertThat(mvcResult.getResponse().getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
    }

    private static Jwt bffServiceJwt(Jwt.Builder builder) {
        return builder
                .header("alg", "RS256")
                .audience(List.of("external-systems-simulator"))
                .claim("azp", "lending-bff-gateway")
                .claim("scope", "simulator.crm.read")
                .subject("lending-bff-gateway")
                .build();
    }

    private static Jwt sagaServiceJwt(Jwt.Builder builder) {
        return builder
                .header("alg", "RS256")
                .audience(List.of("external-systems-simulator"))
                .claim("azp", "lending-saga-orchestrator")
                .claim("scope", "simulator.aml.invoke")
                .subject("lending-saga-orchestrator")
                .build();
    }

    private static Jwt customerLikeJwt(Jwt.Builder builder) {
        return builder
                .header("alg", "RS256")
                .audience(List.of("lending-bff-gateway"))
                .claim("azp", "customer-app")
                .claim("scope", "lending.dashboard.read")
                .subject("customer-user-001")
                .build();
    }

    private static Jwt serviceJwtWithoutSimulatorScope(Jwt.Builder builder) {
        return builder
                .header("alg", "RS256")
                .audience(List.of("external-systems-simulator"))
                .claim("azp", "lending-bff-gateway")
                .claim("scope", "lending.saga.invoke")
                .subject("lending-bff-gateway")
                .build();
    }

    private static Jwt untrustedServiceJwt(Jwt.Builder builder) {
        return builder
                .header("alg", "RS256")
                .audience(List.of("external-systems-simulator"))
                .claim("azp", "unknown-service")
                .claim("scope", "simulator.crm.read")
                .subject("unknown-service")
                .build();
    }
}
