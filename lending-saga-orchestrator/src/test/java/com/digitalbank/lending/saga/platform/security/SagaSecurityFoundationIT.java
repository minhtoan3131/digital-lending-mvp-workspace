package com.digitalbank.lending.saga.platform.security;

import com.digitalbank.lending.saga.AbstractSagaWebIT;
import com.digitalbank.lending.saga.platform.security.diagnostict.OperatorContextResponse;
import com.digitalbank.lending.saga.platform.security.diagnostict.ServiceContextResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Tests the Saga security foundation in the web layer.
 *
 * <p>These tests call protected Saga technical endpoints through
 * {@link MockMvc}. They prove that Saga separates service access from
 * operator access.
 *
 * <p>The internal service context endpoint must accept only a trusted BFF
 * service token with the Saga invoke scope.
 *
 * <p>The operations context endpoint must accept only an operator token with
 * the operations role and the required manual read scope.
 *
 * <p>The tests use mock JWT values and a test JWT decoder configuration.
 * They do not call real Keycloak.
 *
 * <p>The tests also check that diagnostic responses do not expose raw token
 * data.
 */
@Import(TestJwtDecoderConfiguration.class)
class SagaSecurityFoundationIT extends AbstractSagaWebIT {

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void healthEndpoint_ShouldReturnOk_WhenRequestIsAnonymous() throws Exception {
        // Given - Actuator health endpoint does not require authentication

        // When
        var mvcResult = mockMvc.perform(get("/actuator/health"))
                .andReturn();

        // Then
        var response = mvcResult.getResponse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
    }

    @Test
    void serviceContext_ShouldReturnUnauthorized_WhenTokenIsMissing() throws Exception {
        // Given - No token is provided for a protected internal service endpoint

        // When
        var mvcResult = mockMvc.perform(get("/internal/v1/_security/service-context"))
                .andReturn();

        // Then
        var response = mvcResult.getResponse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
    }

    @Test
    void serviceContext_ShouldReturnServiceContext_WhenBffServiceTokenIsValid() throws Exception {
        // Given - A valid BFF service JWT with the required client and scope

        // When
        var mvcResult = mockMvc.perform(get("/internal/v1/_security/service-context")
                        .with(jwt().jwt(SagaSecurityFoundationIT::bffServiceJwt)))
                .andReturn();

        // Then
        var response = mvcResult.getResponse();
        String responseContent = response.getContentAsString();
        ServiceContextResponse contextResponse = objectMapper.readValue(responseContent, ServiceContextResponse.class);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(responseContent).doesNotContain("Bearer", "eyJ");

        assertThat(contextResponse.authorizedParty()).isEqualTo("lending-bff-gateway");
        assertThat(contextResponse.scopes()).containsExactly("lending.saga.invoke");
    }

    @Test
    void serviceContext_ShouldReturnForbidden_WhenTokenIsCustomerToken() throws Exception {
        // Given - A token that belongs to an end customer, not a trusted service

        // When
        var mvcResult = mockMvc.perform(get("/internal/v1/_security/service-context")
                        .with(jwt().jwt(SagaSecurityFoundationIT::customerLikeJwt)))
                .andReturn();

        // Then
        var response = mvcResult.getResponse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void serviceContext_ShouldReturnForbidden_WhenServiceTokenHasNoSagaInvokeScope() throws Exception {
        // Given - A service token without the required lending.saga.invoke scope

        // When
        var mvcResult = mockMvc.perform(get("/internal/v1/_security/service-context")
                        .with(jwt().jwt(builder -> bffServiceJwt(builder)
                                .claim("scope", "simulator.crm.read"))))
                .andReturn();

        // Then
        var response = mvcResult.getResponse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void serviceContext_ShouldReturnForbidden_WhenServiceTokenHasWrongAuthorizedParty() throws Exception {
        // Given - A service token with the correct scope but an untrusted client id

        // When
        var mvcResult = mockMvc.perform(get("/internal/v1/_security/service-context")
                        .with(jwt().jwt(builder -> bffServiceJwt(builder)
                                .claim("azp", "unknown-client"))))
                .andReturn();

        // Then
        var response = mvcResult.getResponse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void operatorContext_ShouldReturnOperatorContext_WhenOperatorTokenIsValid() throws Exception {
        // Given - A valid operator token with the required role and scopes

        // When
        var mvcResult = mockMvc.perform(get("/operations/v1/_security/operator-context")
                        .with(jwt().jwt(SagaSecurityFoundationIT::operatorJwt)))
                .andReturn();

        // Then
        var response = mvcResult.getResponse();
        String responseContent = response.getContentAsString();
        OperatorContextResponse contextResponse = objectMapper.readValue(responseContent, OperatorContextResponse.class);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(responseContent).doesNotContain("Bearer", "eyJ");

        assertThat(contextResponse.subject()).isEqualTo("operator-001");
        assertThat(contextResponse.roles()).containsExactly("LENDING_OPERATIONS");
        assertThat(contextResponse.scopes()).containsExactly("lending.manual.read", "lending.manual.resolve");
    }

    @Test
    void operatorContext_ShouldReturnForbidden_WhenOperatorTokenHasNoManualReadScope() throws Exception {
        // Given - An operator token without the required lending.manual.read scope

        // When
        var mvcResult = mockMvc.perform(get("/operations/v1/_security/operator-context")
                        .with(jwt().jwt(builder -> operatorJwt(builder)
                                .claim("scope", "lending.manual.resolve"))))
                .andReturn();

        // Then
        var response = mvcResult.getResponse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void operatorContext_ShouldReturnForbidden_WhenOperatorTokenHasNoOperationsRole() throws Exception {
        // Given - An operator token with valid scopes but without the LENDING_OPERATIONS role

        // When
        var mvcResult = mockMvc.perform(get("/operations/v1/_security/operator-context")
                        .with(jwt().jwt(builder -> operatorJwt(builder)
                                .claim("roles", List.of("OTHER_ROLE")))))
                .andReturn();

        // Then
        var response = mvcResult.getResponse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void operatorContext_ShouldReturnForbidden_WhenTokenIsServiceToken() throws Exception {
        // Given - A service token tries to access the operations endpoint

        // When
        var mvcResult = mockMvc.perform(get("/operations/v1/_security/operator-context")
                        .with(jwt().jwt(SagaSecurityFoundationIT::bffServiceJwt)))
                .andReturn();

        // Then
        var response = mvcResult.getResponse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
    }

    private static Jwt.Builder bffServiceJwt(Jwt.Builder builder) {
        return builder
                .issuer("http://127.0.0.1:8446/realms/digital-lending-mvp")
                .audience(List.of("lending-saga-orchestrator"))
                .claim("azp", "lending-bff-gateway")
                .claim("scope", "lending.saga.invoke");
    }

    private static Jwt.Builder operatorJwt(Jwt.Builder builder) {
        return builder
                .issuer("http://127.0.0.1:8446/realms/digital-lending-mvp")
                .subject("operator-001")
                .audience(List.of("lending-saga-orchestrator"))
                .claim("roles", List.of("LENDING_OPERATIONS"))
                .claim("scope", "lending.manual.read lending.manual.resolve");
    }

    private static Jwt.Builder customerLikeJwt(Jwt.Builder builder) {
        return builder
                .issuer("http://127.0.0.1:8446/realms/digital-lending-mvp")
                .subject("customer-user-001")
                .audience(List.of("lending-bff-gateway"))
                .claim("cifCode", "CIF000001")
                .claim("scope", "lending.dashboard.read");
    }
}