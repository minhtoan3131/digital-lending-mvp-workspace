package com.digitalbank.lending.simulator.underwriting.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Protects the Machine-to-Machine security boundary of underwriting REST providers.
 *
 * <p>Every request uses a Bearer token that passes through the configured test
 * {@code JwtDecoder}. A rejected request must stop before provider logic and must
 * not create a business call journal entry.</p>
 */
@AutoConfigureMockMvc
class UnderwritingProviderSecurityIT extends AbstractSimulatorSpringBootIT {

    private static final String CORRELATION_ID =
            "11111111-1111-4111-8111-111111111111";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SimulatorCallJournalService journalService;

    /**
     * Verifies that a valid request carrying an authorized Saga service token
     * and exact provider scope is accepted and processed by the provider handler.
     *
     * @param provider the test case fixture containing endpoint, token, and payload
     * @throws Exception if mock request execution fails
     */
    @ParameterizedTest
    @MethodSource("providerCases")
    void provider_ShouldAcceptExactSagaToken_WhenRouteMethodAndScopeMatch(
            ProviderSecurityCase provider) throws Exception {
        var result = mockMvc.perform(post(provider.endpoint())
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + provider.sagaToken())
                        .header("X-Correlation-ID", CORRELATION_ID)
                        .content(provider.requestBody()))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(HttpStatus.OK.value());
        assertThat(journalService.listAll())
                .singleElement()
                .satisfies(entry -> assertThat(entry.callName()).isEqualTo(provider.callName()));
    }

    /**
     * Verifies that a request missing the Authorization header is rejected
     * with an HTTP 401 Unauthorized status and leaves the call journal empty.
     *
     * @param provider the test case fixture containing endpoint and payload
     * @throws Exception if mock request execution fails
     */
    @ParameterizedTest
    @MethodSource("providerCases")
    void provider_ShouldReturnSafeUnauthorizedWithoutJournal_WhenTokenIsMissing(
            ProviderSecurityCase provider) throws Exception {
        var result = mockMvc.perform(post(provider.endpoint())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-ID", CORRELATION_ID)
                        .content(provider.requestBody()))
                .andReturn();

        assertSecurityError(
                result.getResponse().getStatus(),
                result.getResponse().getContentAsString(),
                HttpStatus.UNAUTHORIZED,
                "UNAUTHORIZED",
                "Authentication is required");
        assertThat(journalService.listAll()).isEmpty();
    }

    /**
     * Verifies that a request with an authorized caller identity (Saga) but an invalid scope
     * is rejected with HTTP 403 Forbidden, returns a sanitized error payload, and does not execute provider logic.
     *
     * @param provider the test case fixture containing endpoint and payload
     * @throws Exception if mock request execution fails
     */
    @ParameterizedTest
    @MethodSource("providerCases")
    void provider_ShouldReturnSafeForbiddenWithoutJournal_WhenExactScopeIsMissing(
            ProviderSecurityCase provider) throws Exception {
        var result = perform(provider, "saga-wrong-scope-token");

        assertSecurityError(
                result.getResponse().getStatus(),
                result.getResponse().getContentAsString(),
                HttpStatus.FORBIDDEN,
                "FORBIDDEN",
                "Access is denied");
        assertThat(journalService.listAll()).isEmpty();
    }

    /**
     * Verifies that a request carrying the exact required provider scope but issued by an unauthorized caller (BFF)
     * is rejected with HTTP 403 Forbidden and leaves the call journal empty.
     *
     * @param provider the test case fixture containing endpoint, BFF token, and payload
     * @throws Exception if mock request execution fails
     */
    @ParameterizedTest
    @MethodSource("providerCases")
    void provider_ShouldReturnSafeForbiddenWithoutJournal_WhenCallerIsBff(
            ProviderSecurityCase provider) throws Exception {
        var result = perform(provider, provider.bffToken());

        assertSecurityError(
                result.getResponse().getStatus(),
                result.getResponse().getContentAsString(),
                HttpStatus.FORBIDDEN,
                "FORBIDDEN",
                "Access is denied");
        assertThat(journalService.listAll()).isEmpty();
    }

    /**
     * Verifies that tokens failing authentication (invalid format, wrong audience, or expired)
     * are rejected with HTTP 401 Unauthorized, do not echo the raw token in the response body,
     * and do not trigger provider business execution.
     *
     * @param token the rejected test token string from the test vocabulary
     * @throws Exception if mock request execution fails
     */
    @ParameterizedTest
    @MethodSource("rejectedAuthenticationTokens")
    void provider_ShouldReturnSafeUnauthorizedWithoutJournal_WhenTokenCannotAuthenticate(
            String token) throws Exception {
        ProviderSecurityCase provider = providerCases().findFirst().orElseThrow();

        var result = perform(provider, token);

        assertSecurityError(
                result.getResponse().getStatus(),
                result.getResponse().getContentAsString(),
                HttpStatus.UNAUTHORIZED,
                "UNAUTHORIZED",
                "Authentication is required");
        assertThat(result.getResponse().getContentAsString()).doesNotContain(token);
        assertThat(journalService.listAll()).isEmpty();
    }

    /**
     * Verifies that an invalid HTTP method (PUT instead of POST) on a valid endpoint
     * is rejected without executing provider logic or creating journal entries,
     * even when carrying a valid Saga service token.
     *
     * @param provider the test case fixture containing endpoint, token, and payload
     * @throws Exception if mock request execution fails
     */
    @ParameterizedTest
    @MethodSource("providerCases")
    void provider_ShouldRejectWrongMethodWithoutJournal(ProviderSecurityCase provider)
            throws Exception {
        var result = mockMvc.perform(put(provider.endpoint())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + provider.sagaToken())
                        .header("X-Correlation-ID", CORRELATION_ID)
                        .content(provider.requestBody()))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
        assertThat(journalService.listAll()).isEmpty();
    }

    /**
     * Verifies that a request to an unmatched route on the provider surface is rejected
     * without executing provider logic, even when carrying a valid Saga service token.
     *
     * @param provider the test case fixture containing endpoint, token, and payload
     * @throws Exception if mock request execution fails
     */
    @ParameterizedTest
    @MethodSource("providerCases")
    void provider_ShouldRejectUnmatchedRouteWithoutJournal(ProviderSecurityCase provider)
            throws Exception {
        var result = mockMvc.perform(post(provider.endpoint() + "/unexpected")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + provider.sagaToken())
                        .header("X-Correlation-ID", CORRELATION_ID)
                        .content(provider.requestBody()))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
        assertThat(journalService.listAll()).isEmpty();
    }

    /**
     * Executes a mock HTTP POST request against the specified provider endpoint
     * with standard headers and the provided Bearer token.
     *
     * @param provider the provider test case fixture containing endpoint and payload
     * @param token the Bearer token value to include in the Authorization header
     * @return the execution result containing the HTTP response
     * @throws Exception if mock request execution fails
     */
    private org.springframework.test.web.servlet.MvcResult perform(
            ProviderSecurityCase provider,
            String token) throws Exception {
        return mockMvc.perform(post(provider.endpoint())
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("X-Correlation-ID", CORRELATION_ID)
                        .content(provider.requestBody()))
                .andReturn();
    }

    /**
     * Asserts that the response matches the expected safe error contract and does not leak
     * raw tokens, JWT fragments, or client secrets.
     *
     * @param actualStatus the HTTP status code returned by the server
     * @param responseBody the raw JSON response body
     * @param expectedStatus the expected HTTP status enum
     * @param expectedCode the expected canonical error code string
     * @param expectedMessage the expected user-safe error message
     * @throws Exception if JSON parsing fails
     */
    private void assertSecurityError(
            int actualStatus,
            String responseBody,
            HttpStatus expectedStatus,
            String expectedCode,
            String expectedMessage) throws Exception {
        JsonNode error = objectMapper.readTree(responseBody).path("error");

        assertThat(actualStatus).isEqualTo(expectedStatus.value());
        assertThat(error.path("code").asText()).isEqualTo(expectedCode);
        assertThat(error.path("message").asText()).isEqualTo(expectedMessage);
        assertThat(responseBody).doesNotContain("Bearer", "eyJ", "client_secret");
    }

    /**
     * Provides a stream of test tokens representing various authentication failure modes
     * that the production JWT decoder rejects before route authorization runs.
     *
     * @return a stream of invalid, wrong-audience, and expired test tokens
     */
    private static Stream<String> rejectedAuthenticationTokens() {
        return Stream.of("invalid-token", "wrong-audience-token", "expired-token");
    }

    /**
     * Supplies test cases for all underwriting REST provider endpoints,
     * associating each endpoint with its authorized Saga token, unauthorized BFF token,
     * expected journal call name, and valid request payload.
     *
     * @return a stream of provider security test cases
     */
    private static Stream<ProviderSecurityCase> providerCases() {
        return Stream.of(
                new ProviderSecurityCase(
                        "/simulator/v1/aml/screening-cases",
                        "saga-aml-token",
                        "bff-aml-token",
                        "AML_SCREEN",
                        """
                        {
                          "screeningRequestId": "UW-8bc1ad37-a0b4-46b1-a719-3864d55f406a-AML",
                          "applicationReference": "dc922f8f-e9b8-46e9-99a8-b632058a1c18",
                          "customerReference": "CIF000001"
                        }
                        """),
                new ProviderSecurityCase(
                        "/simulator/v1/cic/credit-reports",
                        "saga-cic-token",
                        "bff-cic-token",
                        "CIC_INQUIRY",
                        """
                        {
                          "inquiryRequestId": "UW-8bc1ad37-a0b4-46b1-a719-3864d55f406a-CIC",
                          "applicationReference": "dc922f8f-e9b8-46e9-99a8-b632058a1c18",
                          "customerReference": "CIF000001"
                        }
                        """),
                new ProviderSecurityCase(
                        "/simulator/v1/ekyc/verification-cases",
                        "saga-ekyc-token",
                        "bff-ekyc-token",
                        "EKYC_VERIFY",
                        """
                        {
                          "verificationRequestId": "UW-8bc1ad37-a0b4-46b1-a719-3864d55f406a-EKYC",
                          "applicationReference": "dc922f8f-e9b8-46e9-99a8-b632058a1c18",
                          "customerReference": "CIF000001"
                        }
                        """));
    }

    /**
     * Encapsulates the configuration and fixture data required to execute security
     * integration test scenarios against an underwriting REST provider endpoint.
     *
     * @param endpoint the target REST endpoint URL
     * @param sagaToken the valid Saga service token carrying the exact provider scope
     * @param bffToken the BFF service token carrying the provider scope but an invalid caller identity
     * @param callName the expected canonical call name in the SimulatorCallJournal
     * @param requestBody the valid JSON request payload
     */
    private record ProviderSecurityCase(
            String endpoint,
            String sagaToken,
            String bffToken,
            String callName,
            String requestBody) {
    }
}