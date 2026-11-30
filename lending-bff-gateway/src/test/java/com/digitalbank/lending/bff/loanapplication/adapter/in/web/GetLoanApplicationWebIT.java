package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationQuery;
import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationResult;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationQueryTimeoutException;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationQueryUnavailableException;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationRejectedException;
import com.digitalbank.lending.bff.platform.security.SecurityTestUtils;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Protects the public read contract and its trusted, scope-checked request boundary. */
class GetLoanApplicationWebIT extends AbstractLoanApplicationWebIT {

    /**
     * All canonical states are readable. Approval adds the amount; a confirmed disbursement adds
     * the transaction ID.
     */
    @ParameterizedTest
    @EnumSource(GetLoanApplicationResult.ApplicationStatus.class)
    void get_ShouldReturnExactPublicView_WhenApplicationIsReadable(
            GetLoanApplicationResult.ApplicationStatus applicationStatus) throws Exception {
        GetLoanApplicationResult result = readResult(applicationStatus);
        given(loadPort.load(any())).willReturn(result);

        MvcResult response = mockMvc.perform(authorizedRead()
                        .header("X-Customer-Subject", "untrusted-subject")
                        .header("X-Customer-Cif-Code", "UNTRUSTED")
                        .queryParam("customerSubject", "untrusted-subject"))
                .andExpect(status().isOk()).andReturn();

        JsonNode expected = objectMapper.readTree("""
                {
                  "data":{
                    "loanApplicationId":"%s","productCode":"CONSUMER_CASH_LOAN_V1",
                    "requestedAmount":50000000,"approvedAmount":%s,"currency":"VND",
                    "termMonths":24,"loanPurpose":"Personal expenses","applicationStatus":"%s",
                    "contractSigned":false,"submittedAt":"%s","updatedAt":"%s",
                    "disbursementTransactionId":%s
                  },
                  "meta":{"correlationId":"%s","timestamp":"%s"}
                }
                """.formatted(APPLICATION_ID, result.approvedAmount(), applicationStatus,
                SUBMITTED_AT, UPDATED_AT, jsonValue(result.disbursementTransactionId()),
                CORRELATION_ID, RESPONSE_AT));
        assertThat(objectMapper.readTree(response.getResponse().getContentAsString()))
                .isEqualTo(expected);
        assertThat(response.getResponse().getContentType())
                .startsWith(MediaType.APPLICATION_JSON_VALUE);
        assertThat(response.getResponse().getHeader("X-Correlation-ID")).isEqualTo(CORRELATION_ID);
        assertThat(response.getResponse().getHeader("X-Idempotency-Replayed")).isNull();

        ArgumentCaptor<GetLoanApplicationQuery> captor =
                ArgumentCaptor.forClass(GetLoanApplicationQuery.class);
        then(loadPort).should().load(captor.capture());
        GetLoanApplicationQuery query = captor.getValue();
        assertThat(query.loanApplicationId()).isEqualTo(APPLICATION_ID);
        assertThat(query.requestContext().correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(query.requestContext().requestTime()).isEqualTo(RESPONSE_AT);
        assertThat(query.requestContext().customerIdentity().subject())
                .isEqualTo("customer-user-001");
        assertThat(query.requestContext().customerIdentity().cifCode()).isEqualTo("CIF000001");
        assertThat(query.requestContext().customerIdentity().scopes())
                .containsExactly("lending.application.read");
        then(signingPort).shouldHaveNoInteractions();
    }

    /** The web response must not reset a signature already confirmed by Saga. */
    @Test
    void get_ShouldPreserveSignatureFlag_WhenSagaReturnsSignedApplication() throws Exception {
        GetLoanApplicationResult original = readResult(
                GetLoanApplicationResult.ApplicationStatus.APPROVED);
        GetLoanApplicationResult signed = new GetLoanApplicationResult(
                original.loanApplicationId(), original.productCode(), original.requestedAmount(),
                original.approvedAmount(), original.currency(), original.termMonths(),
                original.loanPurpose(), original.applicationStatus(), true,
                original.submittedAt(), SIGNED_AT, null);
        given(loadPort.load(any())).willReturn(signed);
        MvcResult response = mockMvc.perform(authorizedRead())
                .andExpect(status().isOk()).andReturn();
        JsonNode data = objectMapper.readTree(response.getResponse().getContentAsString())
                .path("data");
        assertThat(data.path("contractSigned").booleanValue()).isTrue();
        assertThat(data.path("updatedAt").asText()).isEqualTo(SIGNED_AT.toString());
        assertThat(data.size()).isEqualTo(12);
        assertThat(data.has("contractVersion")).isFalse();
        assertThat(data.has("contractSignedAt")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "not-a-uuid", "1-1-4-8-1", "00000000-0000-0000-0000-000000000000",
            "dc922f8f-e9b8-16e9-99a8-b632058a1c18",
            "dc922f8f-e9b8-46e9-79a8-b632058a1c18",
            "DC922F8F-E9B8-46E9-99A8-B632058A1C18"
    })
    void get_ShouldRejectInvalidPathBeforeSaga_WhenIdIsNotCanonicalVersionFour(String rawId)
            throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/loan-applications/" + rawId)
                        .header("X-Correlation-ID", CORRELATION_ID)
                        .with(SecurityTestUtils.validCustomerJwt("lending.application.read")))
                .andExpect(status().isBadRequest()).andReturn();
        assertError(result, "REQUEST_VALIDATION_FAILED", "The request is invalid.", false);
        then(loadPort).shouldHaveNoInteractions();
    }

    /** Missing and wrong-owner outcomes share the same neutral application rejection. */
    @Test
    void get_ShouldReturnNeutralNotFound_WhenSagaRejectsResource() throws Exception {
        given(loadPort.load(any())).willThrow(new LoanApplicationRejectedException(
                LoanApplicationRejectedException.Reason.RESOURCE_NOT_FOUND));
        MvcResult result = mockMvc.perform(authorizedRead())
                .andExpect(status().isNotFound()).andReturn();
        assertError(result, "RESOURCE_NOT_FOUND", "The requested resource was not found.", false);
    }

    @ParameterizedTest
    @MethodSource("queryFailures")
    void get_ShouldMapSafeError_WhenReadFails(
            RuntimeException failure,
            int httpStatus,
            String code,
            String message) throws Exception {
        given(loadPort.load(any())).willThrow(failure);
        MvcResult result = mockMvc.perform(authorizedRead())
                .andExpect(status().is(httpStatus)).andReturn();
        assertError(result, code, message, true);
    }

    static Stream<Arguments> queryFailures() {
        return Stream.of(
                Arguments.of(new LoanApplicationQueryTimeoutException(), 504,
                        "UPSTREAM_TIMEOUT", "The service did not respond in time."),
                Arguments.of(new LoanApplicationQueryUnavailableException(), 503,
                        "SERVICE_TEMPORARILY_UNAVAILABLE",
                        "The service is temporarily unavailable."),
                Arguments.of(new IllegalStateException("Private database error"), 500,
                        "INTERNAL_PROCESSING_ERROR", "The request could not be processed."));
    }

    @Test
    void get_ShouldReturnNewAuthenticationCode_WhenTokenIsMissing() throws Exception {
        MvcResult result = mockMvc.perform(readRequest())
                .andExpect(status().isUnauthorized()).andReturn();
        assertError(result, "AUTHENTICATION_REQUIRED", "Authentication is required.", false);
        assertThat(result.getResponse().getHeader("WWW-Authenticate")).isEqualTo("Bearer");
        then(loadPort).shouldHaveNoInteractions();
    }

    @Test
    void get_ShouldHideDecoderDetails_WhenBearerTokenIsInvalid() throws Exception {
        given(jwtDecoder.decode("invalid-token"))
                .willThrow(new BadJwtException("Private signature validation error"));
        MvcResult result = mockMvc.perform(
                        readRequest().header("Authorization", "Bearer invalid-token"))
                .andExpect(status().isUnauthorized()).andReturn();
        assertError(result, "AUTHENTICATION_REQUIRED", "Authentication is required.", false);
        then(loadPort).shouldHaveNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"lending.application.submit", "lending.contract.sign",
            "lending.dashboard.read", "lending.document.upload"})
    void get_ShouldDenyOtherScopesBeforeSaga_WhenReadScopeIsMissing(String scope) throws Exception {
        MvcResult result = mockMvc.perform(
                        readRequest().with(SecurityTestUtils.validCustomerJwt(scope)))
                .andExpect(status().isForbidden()).andReturn();
        assertError(result, "ACCESS_DENIED", "Access is denied.", false);
        then(loadPort).shouldHaveNoInteractions();
    }

    @Test
    void get_ShouldKeepUnmatchedRoutesDenied_WhenMethodOrChildPathIsWrong() throws Exception {
        mockMvc.perform(put(READ_PATH)
                        .with(SecurityTestUtils.validCustomerJwt("lending.application.read")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(READ_PATH + "/private")
                        .with(SecurityTestUtils.validCustomerJwt("lending.application.read")))
                .andExpect(status().isForbidden());
        then(loadPort).shouldHaveNoInteractions();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"bad-trace", "dc922f8f-e9b8-16e9-99a8-b632058a1c18"})
    void get_ShouldUseOneGeneratedVersionFourTrace_WhenClientTraceIsUnusable(String rawTrace)
            throws Exception {
        given(loadPort.load(any())).willReturn(
                readResult(GetLoanApplicationResult.ApplicationStatus.APPROVED));
        MockHttpServletRequestBuilder request = get(READ_PATH)
                .with(SecurityTestUtils.validCustomerJwt("lending.application.read"));
        if (rawTrace != null) {
            request.header("X-Correlation-ID", rawTrace);
        }
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        String trace = result.getResponse().getHeader("X-Correlation-ID");
        UUID parsed = UUID.fromString(trace);
        assertThat(parsed.version()).isEqualTo(4);
        assertThat(parsed.variant()).isEqualTo(2);
        assertThat(trace).isEqualTo(parsed.toString());
        assertThat(objectMapper.readTree(result.getResponse().getContentAsString())
                .path("meta").path("correlationId").asText()).isEqualTo(trace);
        ArgumentCaptor<GetLoanApplicationQuery> captor =
                ArgumentCaptor.forClass(GetLoanApplicationQuery.class);
        then(loadPort).should().load(captor.capture());
        assertThat(captor.getValue().requestContext().correlationId()).isEqualTo(trace);
    }

    private static String jsonValue(UUID value) {
        return value == null ? "null" : "\"" + value + "\"";
    }
}
