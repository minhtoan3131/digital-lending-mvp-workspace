package com.digitalbank.lending.saga.platform.correlation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.digitalbank.lending.saga.AbstractSagaWebIT;
import com.digitalbank.lending.saga.platform.security.TestJwtDecoderConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;

/**
 * Tests the Saga correlation ID filter through MockMvc.
 *
 * <p>These tests prove that every HTTP response contains
 * {@code X-Correlation-ID}.
 *
 * <p>When the request has a valid canonical UUID v4 correlation ID, Saga
 * must reuse it. When the value is missing or invalid, Saga must create a
 * new UUID v4 value.
 *
 * <p>The tests also prove that security error responses still contain a
 * correlation ID.
 */
@Import(TestJwtDecoderConfiguration.class)
class SagaCorrelationIdFilterIT extends AbstractSagaWebIT {

    private final CorrelationIdResolver resolver = new CorrelationIdResolver();

    /**
     * Checks that Saga reuses a valid incoming correlation ID.
     */
    @Test
    void correlationIdFilter_ShouldReuseCorrelationId_WhenHeaderIsCanonicalUuidV4() throws Exception {
        String correlationId = "11111111-1111-4111-8111-111111111111";

        var mvcResult = mockMvc.perform(get("/actuator/health")
                        .header(CorrelationContext.HEADER_NAME, correlationId))
                .andReturn();

        assertThat(mvcResult.getResponse().getHeader(CorrelationContext.HEADER_NAME))
                .isEqualTo(correlationId);
    }

    /**
     * Checks that Saga creates a new correlation ID when the request does not
     * provide one.
     */
    @Test
    void correlationIdFilter_ShouldCreateCorrelationId_WhenHeaderIsMissing() throws Exception {
        var mvcResult = mockMvc.perform(get("/actuator/health"))
                .andReturn();

        String correlationId = mvcResult.getResponse().getHeader(CorrelationContext.HEADER_NAME);

        assertThat(correlationId).isNotBlank();
        assertThat(resolver.isCanonicalUuidV4(correlationId)).isTrue();
    }

    /**
     * Checks that Saga ignores an invalid incoming correlation ID and creates
     * a new UUID v4 value.
     */
    @Test
    void correlationIdFilter_ShouldCreateCorrelationId_WhenHeaderIsInvalid() throws Exception {
        var mvcResult = mockMvc.perform(get("/actuator/health")
                        .header(CorrelationContext.HEADER_NAME, "invalid"))
                .andReturn();

        String correlationId = mvcResult.getResponse().getHeader(CorrelationContext.HEADER_NAME);

        assertThat(correlationId).isNotBlank();
        assertThat(correlationId).isNotEqualTo("invalid");
        assertThat(resolver.isCanonicalUuidV4(correlationId)).isTrue();
    }

    /**
     * Checks that a security error response also contains a correlation ID.
     *
     * <p>This proves that the correlation filter runs before Spring Security
     * writes the HTTP 401 response.
     */
    @Test
    void correlationIdFilter_ShouldCreateCorrelationId_WhenUnauthorizedResponseIsReturned() throws Exception {
        var mvcResult = mockMvc.perform(get("/internal/v1/_security/service-context"))
                .andReturn();

        String correlationId = mvcResult.getResponse().getHeader(CorrelationContext.HEADER_NAME);

        assertThat(mvcResult.getResponse().getStatus()).isEqualTo(401);
        assertThat(correlationId).isNotBlank();
        assertThat(resolver.isCanonicalUuidV4(correlationId)).isTrue();
    }
}