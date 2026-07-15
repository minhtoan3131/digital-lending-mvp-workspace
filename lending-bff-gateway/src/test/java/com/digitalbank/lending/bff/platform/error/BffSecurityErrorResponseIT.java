package com.digitalbank.lending.bff.platform.error;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.digitalbank.lending.bff.AbstractBffWebIntegrationTest;
import com.digitalbank.lending.bff.platform.security.SecurityTestUtils;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;


/**
 * Tests standard security error responses from the BFF.
 *
 * <p>These tests call a protected BFF endpoint through MockMvc.
 * They check that authentication and authorization errors return
 * the standard BFF error body.
 *
 * <p>The tests also check that the response has {@code X-Correlation-ID}
 * and that the same ID is returned in the error response metadata.
 *
 * <p>These tests do not check Keycloak. They check BFF security error
 * handling inside the web layer.
 */
class BffSecurityErrorResponseIT extends AbstractBffWebIntegrationTest {

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void customerContext_ShouldReturnUnauthorizedError_WhenUnauthenticated() throws Exception {
        // Given
        String correlationId = "c84a0ace-73df-4e8a-917d-e07d993c5508";

        // When
        var mvcResult = mockMvc.perform(get("/api/v1/_security/customer-context")
                        .header("X-Correlation-ID", correlationId))
                .andReturn();

        // Then
        var response = mvcResult.getResponse();
        ApiErrorResponse errorResponse = objectMapper.readValue(response.getContentAsString(), ApiErrorResponse.class);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(response.getHeader("X-Correlation-ID")).isEqualTo(correlationId);
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE))
                .isEqualTo("Bearer");

        assertThat(errorResponse.error()).isNotNull();
        assertThat(errorResponse.error().code()).isEqualTo("UNAUTHORIZED");
        assertThat(errorResponse.error().message()).isEqualTo("Authentication is required");
        assertThat(errorResponse.error().retryable()).isFalse();
        assertThat(errorResponse.error().details()).isEmpty();

        assertThat(errorResponse.meta()).isNotNull();
        assertThat(errorResponse.meta().correlationId()).isEqualTo(correlationId);
    }

    @Test
    void customerContext_ShouldReturnForbiddenError_WhenScopeIsInsufficient() throws Exception {
        // Given
        String correlationId = "c84a0ace-73df-4e8a-917d-e07d993c5508";
        String insufficientScope = "lending.application.submit";

        // When
        var mvcResult = mockMvc.perform(get("/api/v1/_security/customer-context")
                        .header("X-Correlation-ID", correlationId)
                        .with(SecurityTestUtils.validCustomerJwt(insufficientScope)))
                .andReturn();

        // Then
        var response = mvcResult.getResponse();
        ApiErrorResponse errorResponse = objectMapper.readValue(response.getContentAsString(), ApiErrorResponse.class);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
        assertThat(response.getHeader("X-Correlation-ID")).isEqualTo(correlationId);

        assertThat(errorResponse.error()).isNotNull();
        assertThat(errorResponse.error().code()).isEqualTo("FORBIDDEN");
        assertThat(errorResponse.error().message()).isEqualTo("You do not have permission to perform this request");
        assertThat(errorResponse.error().retryable()).isFalse();

        assertThat(errorResponse.meta()).isNotNull();
        assertThat(errorResponse.meta().correlationId()).isEqualTo(correlationId);
    }
}