package com.digitalbank.lending.bff.platform.correlation;

import com.digitalbank.lending.bff.AbstractBffWebIntegrationTest;
import com.digitalbank.lending.bff.platform.security.SecurityTestUtils;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Tests the BFF correlation ID filter.
 *
 * <p>These tests check that the BFF returns {@code X-Correlation-ID}
 * in the response.
 *
 * <p>If the request has a valid correlation ID, the BFF uses it.
 * If the request has no correlation ID, the BFF creates a new UUID.
 * If the request has an invalid correlation ID, the BFF replaces it
 * with a new UUID.
 *
 * <p>These tests also check that unauthorized responses still have
 * {@code X-Correlation-ID}.
 */

class CorrelationIdFilterIT extends AbstractBffWebIntegrationTest {

    private static final String CORRELATION_ID_HEADER = "X-Correlation-ID";
    private static final String UUID_REGEX = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    @Test
    void correlationId_ShouldUseClientCorrelationId_WhenItIsValid() throws Exception {
        // GIVEN
        String clientCorrelationId = "c84a0ace-73df-4e8a-917d-e07d993c5508";

        // WHEN
        var response = mockMvc.perform(get("/api/v1/_security/customer-context")
                        .header(CORRELATION_ID_HEADER, clientCorrelationId)
                        .with(SecurityTestUtils.validCustomerJwt()))
                .andReturn()
                .getResponse();

        // THEN
        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(response.getHeader(CORRELATION_ID_HEADER)).isEqualTo(clientCorrelationId);
    }

    @Test
    void correlationId_ShouldBeGenerated_WhenItIsMissingFromRequest() throws Exception {
        // GIVEN

        // WHEN
        var response = mockMvc.perform(get("/api/v1/_security/customer-context")
                        .with(SecurityTestUtils.validCustomerJwt()))
                .andReturn()
                .getResponse();

        // THEN
        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());

        String generatedId = response.getHeader(CORRELATION_ID_HEADER);
        assertThat(generatedId)
                .isNotBlank()
                .matches(UUID_REGEX);
    }

    @Test
    void correlationId_ShouldBeReplacedWithValidUuid_WhenItIsInvalid() throws Exception {
        // GIVEN
        String invalidCorrelationId = "not-a-uuid";

        // WHEN
        var response = mockMvc.perform(get("/api/v1/_security/customer-context")
                        .header(CORRELATION_ID_HEADER, invalidCorrelationId)
                        .with(SecurityTestUtils.validCustomerJwt()))
                .andReturn()
                .getResponse();

        // THEN
        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());

        String actualCorrelationId = response.getHeader(CORRELATION_ID_HEADER);
        assertThat(actualCorrelationId)
                .isNotBlank()
                .isNotEqualTo(invalidCorrelationId)
                .matches(UUID_REGEX);
    }

    @Test
    void correlationId_ShouldStillBePresentInResponse_WhenRequestIsUnauthorized() throws Exception {
        // GIVEN
        String clientCorrelationId = "c84a0ace-73df-4e8a-917d-e07d993c5508";

        // WHEN
        var response = mockMvc.perform(get("/api/v1/_security/customer-context")
                        .header(CORRELATION_ID_HEADER, clientCorrelationId))
                .andReturn()
                .getResponse();

        // THEN
        assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(response.getHeader(CORRELATION_ID_HEADER)).isEqualTo(clientCorrelationId);
    }
}