package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.security.test.web.servlet.request
        .SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.saga.AbstractSagaWebIT;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationUseCase;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractUseCase;
import com.digitalbank.lending.saga.platform.error.ApiErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Protects exact route authorization before any read/sign use case can run.
 *
 * <p>MockMvc jwt() tests authorization claims, not cryptographic validation.
 * A decoder rejection separately exercises the Bearer authentication path.</p>
 */
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class InternalLoanApplicationSecurityWebIT extends AbstractSagaWebIT {

    private static final String PATH =
            "/internal/v1/loan-applications/dc922f8f-e9b8-46e9-99a8-b632058a1c18";
    private static final String CORRELATION_ID = "11111111-1111-4111-8111-111111111111";

    @MockitoBean(name = "sagaJwtDecoder")
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private GetLoanApplicationUseCase getUseCase;

    @MockitoBean
    private SignLoanContractUseCase signUseCase;

    @Autowired
    private ObjectMapper objectMapper;

    @ParameterizedTest(name = "{0}")
    @MethodSource("operations")
    void request_ShouldReturnAuthenticationRequired_WhenTokenIsMissing(String operation)
            throws Exception {
        var response = mockMvc.perform(request(operation))
                .andExpect(status().isUnauthorized()).andReturn().getResponse();
        assertError(response.getContentAsString(), "AUTHENTICATION_REQUIRED");
        assertThat(response.getHeader("X-Correlation-ID")).isEqualTo(CORRELATION_ID);
        assertNoBusinessCall();
    }

    /** Covers every service identity check for both operations. */
    @ParameterizedTest(name = "{0} / {1}")
    @MethodSource("forbiddenTokens")
    void request_ShouldReturnAccessDenied_WhenServiceClaimsAreWrong(
            String operation, String caseName, Consumer<Jwt.Builder> claims) throws Exception {
        var response = mockMvc.perform(request(operation).with(jwt().jwt(claims)))
                .andExpect(status().isForbidden()).andReturn().getResponse();
        assertError(response.getContentAsString(), "ACCESS_DENIED");
        assertThat(response.getHeader("X-Correlation-ID")).isEqualTo(CORRELATION_ID);
        assertNoBusinessCall();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("operations")
    void request_ShouldReturnSafeAuthenticationError_WhenDecoderRejects(String operation)
            throws Exception {
        String token = "invalid-test-service-token";
        given(jwtDecoder.decode(token)).willThrow(new BadJwtException("Private decoder details"));
        var response = mockMvc.perform(request(operation)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized()).andReturn().getResponse();
        assertError(response.getContentAsString(), "AUTHENTICATION_REQUIRED");
        assertThat(response.getContentAsString()).doesNotContain(token, "Private decoder details");
        assertNoBusinessCall();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("operations")
    void request_ShouldRejectMissingTrustedHeader_WhenServiceTokenIsValid(String operation)
            throws Exception {
        var request = "read".equals(operation) ? get(PATH) : post(PATH + "/contract-signatures")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"contractVersion":"1.0","otpCode":"123456"}
                        """);
        request.header("X-Customer-Subject", "customer-user-001")
                .header("X-Correlation-ID", CORRELATION_ID);
        var response = mockMvc.perform(request.with(jwt().jwt(
                        InternalLoanApplicationSecurityWebIT::bffJwt)))
                .andExpect(status().isBadRequest()).andReturn().getResponse();
        assertError(response.getContentAsString(), "REQUEST_VALIDATION_FAILED");
        assertNoBusinessCall();
    }

    /** Proves that nearby methods and child paths do not inherit permission. */
    @Test
    void request_ShouldRemainDenied_WhenMethodOrChildPathIsOutsideContract() throws Exception {
        List<MockHttpServletRequestBuilder> requests = List.of(
                put(PATH),
                post(PATH),
                get(PATH + "/contract-signatures"),
                get(PATH + "/private"),
                get("/internal/v1/loan-applications"),
                post(PATH + "/contract-signatures/extra"));
        for (var request : requests) {
            mockMvc.perform(request.with(jwt().jwt(
                            InternalLoanApplicationSecurityWebIT::bffJwt)))
                    .andExpect(status().isForbidden());
        }
        assertNoBusinessCall();
    }

    /** Verifies strict parsing with the application's real Jackson configuration. */
    @Test
    void sign_ShouldRejectWrongJsonBeforeUseCase_WhenServiceTokenIsValid() throws Exception {
        var bodies = List.of(
                """
                {"contractVersion":"1.0","otpCode":123456}
                """,
                """
                {"contractVersion":1.0,"otpCode":"123456"}
                """,
                """
                {"contractVersion":"1.0","otpCode":"123456","contractSigned":true}
                """);
        for (int index = 0; index < bodies.size(); index++) {
            var response = mockMvc.perform(request("sign").content(bodies.get(index))
                            .with(jwt().jwt(InternalLoanApplicationSecurityWebIT::bffJwt)))
                    .andExpect(status().isBadRequest()).andReturn().getResponse();
            assertError(response.getContentAsString(), index == 2
                    ? "REQUEST_UNKNOWN_FIELD" : "REQUEST_VALIDATION_FAILED");
        }
        assertNoBusinessCall();
    }

    private void assertError(String body, String code) throws Exception {
        var error = objectMapper.readValue(body, ApiErrorResponse.class);
        assertThat(error.error().code()).isEqualTo(code);
        assertThat(error.error().retryable()).isFalse();
        assertThat(error.error().details()).isEmpty();
        assertThat(error.meta().correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(error.meta().timestamp()).isNotNull();
    }

    private void assertNoBusinessCall() {
        then(getUseCase).shouldHaveNoInteractions();
        then(signUseCase).shouldHaveNoInteractions();
    }

    private static MockHttpServletRequestBuilder request(String operation) {
        var request = "read".equals(operation) ? get(PATH) : post(PATH + "/contract-signatures")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"contractVersion":"1.0","otpCode":"123456"}
                        """);
        return request.header("X-Customer-Subject", "customer-user-001")
                .header("X-Customer-Cif-Code", "CIF000001")
                .header("X-Correlation-ID", CORRELATION_ID);
    }

    private static void bffJwt(Jwt.Builder builder) {
        builder.subject("service-account-lending-bff-gateway")
                .audience(List.of("lending-saga-orchestrator"))
                .claim("azp", "lending-bff-gateway")
                .claim("scope", "lending.saga.invoke");
    }

    private static Stream<String> operations() {
        return Stream.of("read", "sign");
    }

    private static Stream<Arguments> forbiddenTokens() {
        return Stream.of("read", "sign").flatMap(operation -> Stream.of(
                Arguments.of(operation, "wrong audience", (Consumer<Jwt.Builder>) builder -> {
                    bffJwt(builder);
                    builder.audience(List.of("another-service"));
                }),
                Arguments.of(operation, "wrong authorized party",
                        (Consumer<Jwt.Builder>) builder -> {
                            bffJwt(builder);
                            builder.claim("azp", "another-client");
                        }),
                Arguments.of(operation, "missing scope", (Consumer<Jwt.Builder>) builder -> {
                    bffJwt(builder);
                    builder.claim("scope", "");
                }),
                Arguments.of(operation, "customer token", (Consumer<Jwt.Builder>) builder -> {
                    builder.subject("customer-user-001")
                            .audience(List.of("lending-bff-gateway"))
                            .claim("azp", "customer-web")
                            .claim("scope", "lending.application.read lending.contract.sign");
                })));
    }
}
