package com.digitalbank.lending.bff.platform.security;

import com.digitalbank.lending.bff.AbstractBffWebIntegrationTest;
import com.digitalbank.lending.bff.platform.security.diagnostic.CustomerContextResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Tests the BFF security foundation in the web layer.
 *
 * <p>These tests call BFF endpoints through MockMvc.
 * They check public access, protected access, scope checks,
 * and the customer context response.
 *
 * <p>The tests also check that the customer context response does not
 * expose the raw Bearer token and returns a masked CIF code.
 *
 * <p>These tests do not call Keycloak. They use test JWT objects.
 */
class BffSecurityFoundationIT extends AbstractBffWebIntegrationTest {

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void actuatorHealth_ShouldReturn200_WhenUnauthenticated() throws Exception {
        // Given - Actuator health endpoint does not require authentication

        // When
        var mvcResult = mockMvc.perform(get("/actuator/health"))
                .andReturn();

        // Then
        var response = mvcResult.getResponse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
    }

    @Test
    void customerContext_ShouldReturn401_WhenUnauthenticated() throws Exception {
        // Given - No token is provided for a protected endpoint

        // When
        var mvcResult = mockMvc.perform(get("/api/v1/_security/customer-context"))
                .andReturn();

        // Then
        var response = mvcResult.getResponse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
    }

    @Test
    void customerContext_ShouldReturn403_WhenInsufficientScope() throws Exception {
        // Given
        String insufficientScope = "lending.application.submit";

        // When
        var mvcResult = mockMvc.perform(get("/api/v1/_security/customer-context")
                        .with(SecurityTestUtils.validCustomerJwt(insufficientScope)))
                .andReturn();

        // Then
        var response = mvcResult.getResponse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void customerContext_ShouldReturnMaskedContext_WhenTokenHasRequiredScope() throws Exception {
        // Given
        String correlationId = "c84a0ace-73df-4e8a-917d-e07d993c5508";
        String requiredScope = "lending.dashboard.read";

        // When
        var mvcResult = mockMvc.perform(get("/api/v1/_security/customer-context")
                        .header("X-Correlation-ID", correlationId)
                        .with(SecurityTestUtils.validCustomerJwt(requiredScope)))
                .andReturn();

        // Then
        var response = mvcResult.getResponse();
        String responseContent = response.getContentAsString();
        CustomerContextResponse contextResponse = objectMapper.readValue(responseContent, CustomerContextResponse.class);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(responseContent).doesNotContain("Bearer", "eyJ");

        assertThat(contextResponse.subject()).isEqualTo("customer-user-001");
        assertThat(contextResponse.cifCodeMasked()).isEqualTo("CIF****01");
        assertThat(contextResponse.correlationId()).isEqualTo(correlationId);
    }
}