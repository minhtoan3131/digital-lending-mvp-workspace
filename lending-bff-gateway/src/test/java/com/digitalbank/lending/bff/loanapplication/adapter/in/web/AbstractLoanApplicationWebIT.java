package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.digitalbank.lending.bff.AbstractBffWebIntegrationTest;
import com.digitalbank.lending.bff.loanapplication.application.ConfirmDisbursementPort;
import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationResult;
import com.digitalbank.lending.bff.loanapplication.application.LoadLoanApplicationPort;
import com.digitalbank.lending.bff.loanapplication.application.SagaLoanApplicationSubmissionPort;
import com.digitalbank.lending.bff.loanapplication.application.SignLoanContractPort;
import com.digitalbank.lending.bff.loanapplication.application.SignLoanContractResult;
import com.digitalbank.lending.bff.platform.error.ApiErrorResponse;
import com.digitalbank.lending.bff.platform.security.SecurityTestUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Shares a network-free web context for public application tests.
 *
 * <p>Real filters, security, controllers, and application services still run.
 * Only external ports, token decoding, and time are controlled. Request dumps
 * are disabled because signing bodies contain an OTP.</p>
 */
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
abstract class AbstractLoanApplicationWebIT extends AbstractBffWebIntegrationTest {

    static final UUID APPLICATION_ID = UUID.fromString("dc922f8f-e9b8-46e9-99a8-b632058a1c18");
    static final UUID DISBURSEMENT_ID = UUID.fromString("5d4c3b2a-1f0e-4d9c-8b7a-6f5e4d3c2b1a");
    static final String READ_PATH = "/api/v1/loan-applications/" + APPLICATION_ID;
    static final String SIGN_PATH = READ_PATH + "/contract-signatures";
    static final String CORRELATION_ID = "11111111-1111-4111-8111-111111111111";
    static final Instant SUBMITTED_AT = Instant.parse("2026-08-19T09:55:00Z");
    static final Instant UPDATED_AT = Instant.parse("2026-08-19T09:56:00Z");
    static final Instant SIGNED_AT = Instant.parse("2026-08-19T09:57:00Z");
    static final Instant RESPONSE_AT = Instant.parse("2026-08-19T10:00:00Z");

    @Autowired
    ObjectMapper objectMapper;

    @MockitoBean
    LoadLoanApplicationPort loadPort;

    @MockitoBean
    SignLoanContractPort signingPort;

    @MockitoBean
    ConfirmDisbursementPort confirmationPort;

    @MockitoBean
    SagaLoanApplicationSubmissionPort submissionPort;

    // Replace the named decoder supplied by the existing test base.
    @MockitoBean(name = "testJwtDecoder")
    JwtDecoder jwtDecoder;

    @MockitoBean(name = "clock")
    Clock clock;

    @BeforeEach
    void configureTime() {
        given(clock.instant()).willReturn(RESPONSE_AT);
        given(clock.getZone()).willReturn(ZoneOffset.UTC);
    }

    static MockHttpServletRequestBuilder readRequest() {
        return get(READ_PATH).header("X-Correlation-ID", CORRELATION_ID);
    }

    static MockHttpServletRequestBuilder authorizedRead() {
        return readRequest().with(SecurityTestUtils.validCustomerJwt("lending.application.read"));
    }

    static MockHttpServletRequestBuilder signRequest(String body) {
        return post(SIGN_PATH).header("X-Correlation-ID", CORRELATION_ID)
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    static MockHttpServletRequestBuilder authorizedSign(String body) {
        return signRequest(body).with(SecurityTestUtils.validCustomerJwt("lending.contract.sign"));
    }

    static String validSignBody() {
        return """
                {"contractVersion":"1.0","otpCode":"123456"}
                """;
    }

    static GetLoanApplicationResult readResult(GetLoanApplicationResult.ApplicationStatus status) {
        boolean hasApprovedAmount = Set.of(
                GetLoanApplicationResult.ApplicationStatus.APPROVED,
                GetLoanApplicationResult.ApplicationStatus.DISBURSING,
                GetLoanApplicationResult.ApplicationStatus.DISBURSED,
                GetLoanApplicationResult.ApplicationStatus.DISBURSEMENT_FAILED).contains(status);
        return new GetLoanApplicationResult(APPLICATION_ID, "CONSUMER_CASH_LOAN_V1",
                50000000L, hasApprovedAmount ? Long.valueOf(50000000L) : null,
                "VND", 24, "Personal expenses", status, false, SUBMITTED_AT, UPDATED_AT,
                status.hasDisbursementTransaction() ? DISBURSEMENT_ID : null);
    }

    static SignLoanContractResult signedResult(String version) {
        return new SignLoanContractResult(APPLICATION_ID, version, true, SIGNED_AT);
    }

    /** Asserts the full error envelope independently of the production handler. */
    void assertError(
            MvcResult result,
            String code,
            String message,
            boolean retryable) throws Exception {
        assertThat(result.getResponse().getContentType())
                .startsWith(MediaType.APPLICATION_JSON_VALUE);
        assertThat(result.getResponse().getHeader("X-Correlation-ID")).isEqualTo(CORRELATION_ID);
        assertThat(result.getResponse().getHeader("X-Idempotency-Replayed")).isNull();
        JsonNode actual = objectMapper.readTree(result.getResponse().getContentAsString());
        JsonNode expected = objectMapper.readTree("""
                {
                  "error":{"code":"%s","message":"%s","retryable":%s,"details":[]},
                  "meta":{"correlationId":"%s","timestamp":"%s"}
                }
                """.formatted(code, message, retryable, CORRELATION_ID, RESPONSE_AT));
        assertThat(actual).isEqualTo(expected);
        ApiErrorResponse typed = objectMapper.treeToValue(actual, ApiErrorResponse.class);
        assertThat(typed.error().details()).isEmpty();
    }
}
