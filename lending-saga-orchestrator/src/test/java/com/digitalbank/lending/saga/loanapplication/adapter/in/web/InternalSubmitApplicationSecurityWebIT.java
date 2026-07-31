package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.CIF_CODE;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.CUSTOMER_SUBJECT;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.IDEMPOTENCY_KEY;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.INVALID_SERVICE_TOKEN;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.request;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.requestWithTrustedContext;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.validBody;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.wrongAudienceServiceJwt;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.wrongAuthorizedPartyServiceJwt;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.wrongScopeServiceJwt;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request
        .SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.saga.AbstractSagaWebIT;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.platform.security.TestJwtDecoderConfiguration;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Protects the internal service-token and trusted-customer security boundary.
 *
 * <p>Only the expected BFF service identity may reach submission. Trusted
 * customer headers are accepted only after service authentication and must
 * satisfy their exact format. Every rejection must leave PostgreSQL empty.</p>
 */
@Import(TestJwtDecoderConfiguration.class)
class InternalSubmitApplicationSecurityWebIT extends AbstractSagaWebIT {

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Autowired
    private IdempotencyRecordStore idempotencyRecordStore;

    @MockitoBean(name = "testJwtDecoder")
    private JwtDecoder jwtDecoder;

    @Test
    void submit_ShouldReturnUnauthorizedAndCreateNoState_WhenTokenIsMissing()
            throws Exception {
        mockMvc.perform(request(validBody(), IDEMPOTENCY_KEY))
                .andExpect(status().isUnauthorized());

        assertNoSubmitState();
    }

    @Test
    void submit_ShouldReturnForbiddenAndCreateNoState_WhenTokenIsCustomerToken()
            throws Exception {
        mockMvc.perform(
                        request(validBody(), IDEMPOTENCY_KEY)
                                .with(jwt().jwt(
                                        InternalSubmitApplicationWebTestFixtures::customerJwt)))
                .andExpect(status().isForbidden());

        assertNoSubmitState();
    }

    /**
     * Verifies audience, authorized party, and scope at the real filter chain.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("forbiddenServiceTokenCases")
    void submit_ShouldReturnForbiddenAndCreateNoState_WhenServiceTokenIsWrong(
            String caseName,
            Consumer<Jwt.Builder> jwtCustomizer) throws Exception {
        mockMvc.perform(
                        request(validBody(), IDEMPOTENCY_KEY)
                                .with(jwt().jwt(jwtCustomizer)))
                .andExpect(status().isForbidden());

        assertNoSubmitState();
    }

    /**
     * Verifies invalid service-token handling without leaking decoder details.
     */
    @Test
    void submit_ShouldReturnSafeUnauthorized_WhenServiceTokenIsInvalid() throws Exception {
        given(jwtDecoder.decode(INVALID_SERVICE_TOKEN))
                .willThrow(new BadJwtException("JWT signature is invalid"));

        String response = mockMvc.perform(
                        request(validBody(), IDEMPOTENCY_KEY)
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + INVALID_SERVICE_TOKEN))
                .andExpect(status().isUnauthorized())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(response)
                .doesNotContain(INVALID_SERVICE_TOKEN)
                .doesNotContainIgnoringCase("signature")
                .doesNotContain("BadJwtException");
        assertNoSubmitState();
    }

    @Test
    void submit_ShouldRejectMissingTrustedCustomerHeaderBeforePersistence()
            throws Exception {
        mockMvc.perform(
                        request(validBody(), IDEMPOTENCY_KEY, null)
                                .with(jwt().jwt(
                                        InternalSubmitApplicationWebTestFixtures::bffServiceJwt)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("REQUEST_VALIDATION_FAILED"));

        assertNoSubmitState();
    }

    /**
     * Verifies that authenticated callers still need valid trusted context.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("malformedTrustedContextCases")
    void submit_ShouldRejectMalformedTrustedContextBeforePersistence(
            String caseName,
            String customerSubject,
            String cifCode) throws Exception {
        mockMvc.perform(requestWithTrustedContext(customerSubject, cifCode))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("REQUEST_VALIDATION_FAILED"));

        assertNoSubmitState();
    }

    private static Stream<Arguments> forbiddenServiceTokenCases() {
        return Stream.of(
                Arguments.of("wrong audience", wrongAudienceServiceJwt()),
                Arguments.of("wrong authorized party", wrongAuthorizedPartyServiceJwt()),
                Arguments.of("wrong scope", wrongScopeServiceJwt()));
    }

    private static Stream<Arguments> malformedTrustedContextCases() {
        return Stream.of(
                Arguments.of(
                        "subject has surrounding whitespace",
                        " customer-001 ",
                        CIF_CODE),
                Arguments.of(
                        "subject is over 128 characters",
                        "S".repeat(129),
                        CIF_CODE),
                Arguments.of("cif is too short", CUSTOMER_SUBJECT, "CIF1"),
                Arguments.of("cif contains lowercase", CUSTOMER_SUBJECT, "cif000001"),
                Arguments.of("cif contains punctuation", CUSTOMER_SUBJECT, "CIF-000001"));
    }

    /**
     * Verifies that a rejected request creates no durable submit state.
     */
    private void assertNoSubmitState() {
        assertThat(loanApplicationStore.count()).isZero();
        assertThat(idempotencyRecordStore.count()).isZero();
        assertThat(documentReferenceCount()).isZero();
    }

    private long documentReferenceCount() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM loan_document_reference",
                Long.class);
        return count == null ? 0L : count;
    }
}
