package com.digitalbank.lending.saga.platform.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.digitalbank.lending.saga.AbstractSagaWebIT;
import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
import com.digitalbank.lending.saga.platform.security.TestJwtDecoderConfiguration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Tests Saga security error responses.
 *
 * <p>These tests prove that authentication and authorization failures use
 * the standard Saga error response format.
 *
 * <p>The response must include the same correlation ID in the response
 * header and in the error body.
 *
 * <p>The response body must be safe. It must not expose Bearer tokens,
 * raw JWT text, exception names, or stack traces.
 */
@Import(TestJwtDecoderConfiguration.class)
class SagaSecurityErrorResponseIT extends AbstractSagaWebIT {

    private static final String CORRELATION_ID = "11111111-1111-4111-8111-111111111111";

    /**
     * Checks that a missing token returns a safe HTTP 401 error response.
     */
    @Test
    void authenticationEntryPoint_ShouldReturnSafeUnauthorizedBody_WhenTokenIsMissing() throws Exception {
        var mvcResult = mockMvc.perform(get("/internal/v1/_security/service-context")
                        .header(CorrelationContext.HEADER_NAME, CORRELATION_ID))
                .andReturn();

        String body = mvcResult.getResponse().getContentAsString();

        assertThat(mvcResult.getResponse().getStatus()).isEqualTo(401);
        assertThat(mvcResult.getResponse().getHeader(CorrelationContext.HEADER_NAME))
                .isEqualTo(CORRELATION_ID);

        assertThat(body).contains("\"code\":\"UNAUTHORIZED\"");
        assertThat(body).contains("\"correlationId\":\"" + CORRELATION_ID + "\"");
        assertThat(body).doesNotContain("Bearer", "eyJ", "Exception", "stackTrace");
    }

    /**
     * Checks that a service token without the required scope returns a safe
     * HTTP 403 error response.
     */
    @Test
    void accessDeniedHandler_ShouldReturnSafeForbiddenBody_WhenServiceTokenHasNoSagaInvokeScope() throws Exception {
        var mvcResult = mockMvc.perform(get("/internal/v1/_security/service-context")
                        .header(CorrelationContext.HEADER_NAME, CORRELATION_ID)
                        .with(jwt().jwt(SagaSecurityErrorResponseIT::bffServiceJwtWithoutSagaInvokeScope)))
                .andReturn();

        String body = mvcResult.getResponse().getContentAsString();

        assertThat(mvcResult.getResponse().getStatus()).isEqualTo(403);
        assertThat(mvcResult.getResponse().getHeader(CorrelationContext.HEADER_NAME))
                .isEqualTo(CORRELATION_ID);

        assertThat(body).contains("\"code\":\"FORBIDDEN\"");
        assertThat(body).contains("\"correlationId\":\"" + CORRELATION_ID + "\"");
        assertThat(body).doesNotContain("Bearer", "eyJ", "Exception", "stackTrace");
    }

    /**
     * Creates a mock BFF service JWT without the Saga invoke scope.
     *
     * <p>The token has the correct issuer, audience, and authorized party,
     * but it does not have {@code lending.saga.invoke}. Saga must reject it
     * with HTTP 403.
     *
     * @param builder the JWT builder
     * @return the updated JWT builder
     */
    private static Jwt.Builder bffServiceJwtWithoutSagaInvokeScope(Jwt.Builder builder) {
        return builder
                .issuer("http://127.0.0.1:8446/realms/digital-lending-mvp")
                .audience(List.of("lending-saga-orchestrator"))
                .claim("azp", "lending-bff-gateway")
                .claim("scope", "simulator.crm.read");
    }
}