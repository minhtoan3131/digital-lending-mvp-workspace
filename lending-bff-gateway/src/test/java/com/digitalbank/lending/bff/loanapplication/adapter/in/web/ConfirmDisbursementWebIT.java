package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.bff.loanapplication.application.ConfirmDisbursementCommand;
import com.digitalbank.lending.bff.loanapplication.application.ConfirmDisbursementResult;
import com.digitalbank.lending.bff.loanapplication.application.DisbursementConfirmationUnavailableException;
import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationResult;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationRejectedException;
import com.digitalbank.lending.bff.platform.security.SecurityTestUtils;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Protects the public confirmation input, the response, every error, the security rules and the
 * privacy of logs. Saga rules are port outcomes, not repeated here.
 */
@ExtendWith(OutputCaptureExtension.class)
class ConfirmDisbursementWebIT extends AbstractLoanApplicationWebIT {

    static final String DISBURSEMENT_PATH = READ_PATH + "/disbursements";
    static final String CONFIRM_SCOPE = "lending.disbursement.confirm";
    static final String IDEMPOTENCY_KEY = "7f1d2c3b-4a5e-4f60-8a7b-9c0d1e2f3a4b";
    static final UUID TRANSACTION_ID = UUID.fromString("f35e1437-c52f-4be0-93ce-e91956bd82df");
    static final Instant ACCEPTED_AT = Instant.parse("2026-08-19T09:58:00Z");

    /** The identity comes from the token only. Fake headers and a fake query value are ignored. */
    @ParameterizedTest(name = "replayed = {0}")
    @ValueSource(booleans = {false, true})
    void confirm_ShouldReturnAcceptedWithTrustedInput_WhenRequestIsValid(boolean replayed)
            throws Exception {
        given(confirmationPort.confirm(any())).willReturn(acceptedResult(replayed));

        MvcResult result = mockMvc.perform(authorizedConfirm(validBody())
                        .header("X-Customer-Subject", "untrusted-subject")
                        .header("X-Customer-Cif-Code", "UNTRUSTED")
                        .queryParam("cifCode", "UNTRUSTED"))
                .andExpect(status().isAccepted()).andReturn();

        assertAccepted(result, replayed);
        ArgumentCaptor<ConfirmDisbursementCommand> captor =
                ArgumentCaptor.forClass(ConfirmDisbursementCommand.class);
        then(confirmationPort).should().confirm(captor.capture());
        ConfirmDisbursementCommand command = captor.getValue();
        assertThat(command.loanApplicationId()).isEqualTo(APPLICATION_ID);
        assertThat(command.idempotencyKey()).isEqualTo(UUID.fromString(IDEMPOTENCY_KEY));
        assertThat(command.approvedAmount()).isEqualTo(50000000L);
        assertThat(command.requestContext().correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(command.requestContext().customerIdentity().subject())
                .isEqualTo("customer-user-001");
        assertThat(command.requestContext().customerIdentity().cifCode()).isEqualTo("CIF000001");
        assertThat(command.requestContext().customerIdentity().scopes())
                .containsExactly(CONFIRM_SCOPE);
        then(loadPort).shouldHaveNoInteractions();
        then(signingPort).shouldHaveNoInteractions();
    }

    @ParameterizedTest(name = "amount {0}")
    @ValueSource(longs = {1L, 50000000L, Long.MAX_VALUE})
    void confirm_ShouldPassExactAmount_WhenAmountIsPositiveInt64(long amount) throws Exception {
        given(confirmationPort.confirm(any())).willReturn(acceptedResult(false));

        mockMvc.perform(authorizedConfirm("{\"approvedAmount\":" + amount + "}"))
                .andExpect(status().isAccepted());

        ArgumentCaptor<ConfirmDisbursementCommand> captor =
                ArgumentCaptor.forClass(ConfirmDisbursementCommand.class);
        then(confirmationPort).should().confirm(captor.capture());
        assertThat(captor.getValue().approvedAmount()).isEqualTo(amount);
    }

    @ParameterizedTest(name = "case {index}")
    @MethodSource("invalidBodies")
    void confirm_ShouldRejectInvalidBodyBeforeSaga_WhenPublicInputIsMalformed(String body)
            throws Exception {
        MvcResult result = mockMvc.perform(authorizedConfirm(body))
                .andExpect(status().isBadRequest()).andReturn();

        assertError(result, "REQUEST_VALIDATION_FAILED", "The request is invalid.", false);
        then(confirmationPort).shouldHaveNoInteractions();
    }

    static Stream<String> invalidBodies() {
        return Stream.of(
                "", "null", "[]", "123", "{", "{}",
                "{\"approvedAmount\":null}",
                "{\"approvedAmount\":0}",
                "{\"approvedAmount\":-1}",
                "{\"approvedAmount\":50000000.0}",
                "{\"approvedAmount\":1e3}",
                "{\"approvedAmount\":\"50000000\"}",
                "{\"approvedAmount\":true}",
                "{\"approvedAmount\":[]}",
                "{\"approvedAmount\":{}}",
                "{\"approvedAmount\":9223372036854775808}",
                "{\"approvedAmount\":1,\"approvedAmount\":2}",
                validBody() + " {}",
                validBody() + " true");
    }

    /** Public requests cannot assign fields owned by backend processing. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "customerSubject",
            "cifCode",
            "applicationStatus",
            "disbursementTransactionId",
            "executionStatus",
            "feeAmount",
            "coreTraceNo"
    })
    void confirm_ShouldRejectBackendOwnedFieldWithoutCallingSaga(String field) throws Exception {
        String body = "{\"approvedAmount\":50000000,\"" + field + "\":\"untrusted\"}";

        MvcResult result = mockMvc.perform(authorizedConfirm(body))
                .andExpect(status().isBadRequest()).andReturn();

        assertError(result, "REQUEST_UNKNOWN_FIELD",
                "The request contains an unsupported field.", false);
        then(confirmationPort).shouldHaveNoInteractions();
    }

    @ParameterizedTest(name = "case {index}")
    @ValueSource(strings = {"not-a-uuid", "1-1-4-8-1",
            "dc922f8f-e9b8-16e9-99a8-b632058a1c18",
            "dc922f8f-e9b8-46e9-79a8-b632058a1c18",
            "DC922F8F-E9B8-46E9-99A8-B632058A1C18"})
    void confirm_ShouldRejectInvalidPathBeforeSaga_WhenIdIsNotCanonicalVersionFour(String rawId)
            throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/loan-applications/" + rawId
                        + "/disbursements")
                        .header("X-Correlation-ID", CORRELATION_ID)
                        .header("X-Idempotency-Key", IDEMPOTENCY_KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(validBody())
                        .with(SecurityTestUtils.validCustomerJwt(CONFIRM_SCOPE)))
                .andExpect(status().isBadRequest()).andReturn();

        assertError(result, "REQUEST_VALIDATION_FAILED", "The request is invalid.", false);
        then(confirmationPort).shouldHaveNoInteractions();
    }

    /** A missing key is a client error, never a {@code 500}. */
    @Test
    void confirm_ShouldReturnKeyRequired_WhenIdempotencyKeyIsMissing() throws Exception {
        MvcResult result = mockMvc.perform(requestWithoutKey())
                .andExpect(status().isBadRequest()).andReturn();

        assertError(result, "IDEMPOTENCY_KEY_REQUIRED", "The idempotency key is required.", false);
        then(confirmationPort).shouldHaveNoInteractions();
    }

    @ParameterizedTest(name = "case {index}")
    @ValueSource(strings = {"not-a-uuid",
            "7f1d2c3b4a5e4f608a7b9c0d1e2f3a4b",
            "7F1D2C3B-4A5E-4F60-8A7B-9C0D1E2F3A4B",
            " 7f1d2c3b-4a5e-4f60-8a7b-9c0d1e2f3a4",
            "7f1d2c3b-4a5e-1f60-8a7b-9c0d1e2f3a4b",
            "7f1d2c3b-4a5e-4f60-7a7b-9c0d1e2f3a4b"})
    void confirm_ShouldReturnKeyInvalid_WhenKeyIsNotCanonicalVersionFour(String key)
            throws Exception {
        MvcResult result = mockMvc.perform(requestWithoutKey().header("X-Idempotency-Key", key))
                .andExpect(status().isBadRequest()).andReturn();

        assertError(result, "IDEMPOTENCY_KEY_INVALID", "The idempotency key is invalid.", false);
        then(confirmationPort).shouldHaveNoInteractions();
    }

    @ParameterizedTest(name = "case {index}")
    @MethodSource("rejections")
    void confirm_ShouldMapExactBusinessError_WhenSagaRejectsConfirmation(
            LoanApplicationRejectedException.Reason reason,
            int httpStatus,
            String code,
            String message,
            boolean retryable) throws Exception {
        given(confirmationPort.confirm(any())).willThrow(new LoanApplicationRejectedException(reason));

        MvcResult result = mockMvc.perform(authorizedConfirm(validBody()))
                .andExpect(status().is(httpStatus)).andReturn();

        assertError(result, code, message, retryable);
        then(loadPort).shouldHaveNoInteractions();
    }

    static Stream<Arguments> rejections() {
        return Stream.of(
                Arguments.of(LoanApplicationRejectedException.Reason.REQUEST_VALIDATION_FAILED,
                        400, "REQUEST_VALIDATION_FAILED", "The request is invalid.", false),
                Arguments.of(LoanApplicationRejectedException.Reason.REQUEST_UNKNOWN_FIELD,
                        400, "REQUEST_UNKNOWN_FIELD",
                        "The request contains an unsupported field.", false),
                Arguments.of(LoanApplicationRejectedException.Reason.IDEMPOTENCY_KEY_REQUIRED,
                        400, "IDEMPOTENCY_KEY_REQUIRED",
                        "The idempotency key is required.", false),
                Arguments.of(LoanApplicationRejectedException.Reason.IDEMPOTENCY_KEY_INVALID,
                        400, "IDEMPOTENCY_KEY_INVALID", "The idempotency key is invalid.", false),
                Arguments.of(LoanApplicationRejectedException.Reason.RESOURCE_NOT_FOUND,
                        404, "RESOURCE_NOT_FOUND", "The requested resource was not found.", false),
                Arguments.of(LoanApplicationRejectedException.Reason.IDEMPOTENCY_PAYLOAD_CONFLICT,
                        409, "IDEMPOTENCY_PAYLOAD_CONFLICT",
                        "The idempotency key was already used with different data.", false),
                Arguments.of(LoanApplicationRejectedException.Reason.APPLICATION_STATE_CONFLICT,
                        409, "APPLICATION_STATE_CONFLICT",
                        "The application is not in a valid state for this operation.", false),
                Arguments.of(
                        LoanApplicationRejectedException.Reason.DISBURSEMENT_CONFIRMATION_INVALID,
                        409, "DISBURSEMENT_CONFIRMATION_INVALID",
                        "The disbursement confirmation is not valid.", false),
                Arguments.of(LoanApplicationRejectedException.Reason.CONCURRENT_UPDATE_CONFLICT,
                        409, "CONCURRENT_UPDATE_CONFLICT",
                        "The application was updated by another request.", true));
    }

    /** Unavailability has an uncertain outcome: no second call, no recovery read. */
    @Test
    void confirm_ShouldReturn503WithoutRetry_WhenConfirmationIsUnavailable() throws Exception {
        given(confirmationPort.confirm(any()))
                .willThrow(new DisbursementConfirmationUnavailableException());

        MvcResult result = mockMvc.perform(authorizedConfirm(validBody()))
                .andExpect(status().isServiceUnavailable()).andReturn();

        assertError(result, "SERVICE_TEMPORARILY_UNAVAILABLE",
                "The service is temporarily unavailable.", true);
        then(confirmationPort).should().confirm(any());
        then(loadPort).shouldHaveNoInteractions();
    }

    @Test
    void confirm_ShouldReturn500_WhenBffFailsUnexpectedly() throws Exception {
        given(confirmationPort.confirm(any())).willThrow(new IllegalStateException("private detail"));

        MvcResult result = mockMvc.perform(authorizedConfirm(validBody()))
                .andExpect(status().isInternalServerError()).andReturn();

        assertError(result, "INTERNAL_PROCESSING_ERROR", "The request could not be processed.", true);
        assertThat(result.getResponse().getContentAsString()).doesNotContain("private detail");
    }

    @Test
    void confirm_ShouldReturnAuthenticationRequired_WhenTokenIsMissing() throws Exception {
        MvcResult result = mockMvc.perform(confirmRequest(validBody()))
                .andExpect(status().isUnauthorized()).andReturn();

        assertError(result, "AUTHENTICATION_REQUIRED", "Authentication is required.", false);
        then(confirmationPort).shouldHaveNoInteractions();
    }

    /** Both invalid and expired token failures must use the scoped Bearer error handler. */
    @ParameterizedTest(name = "case {index}")
    @ValueSource(strings = {"invalid-token", "expired-token"})
    void confirm_ShouldHideTokenFailureDetails_WhenBearerTokenIsRejected(String token)
            throws Exception {
        if (token.equals("expired-token")) {
            given(jwtDecoder.decode(token)).willThrow(new JwtValidationException(
                    "Private token expiry details", List.of(new OAuth2Error("invalid_token"))));
        } else {
            given(jwtDecoder.decode(token))
                    .willThrow(new BadJwtException("Private signature error"));
        }

        MvcResult result = mockMvc.perform(confirmRequest(validBody())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized()).andReturn();

        assertError(result, "AUTHENTICATION_REQUIRED", "Authentication is required.", false);
        then(confirmationPort).shouldHaveNoInteractions();
    }

    @ParameterizedTest(name = "case {index}")
    @ValueSource(strings = {"lending.application.read", "lending.application.submit",
            "lending.dashboard.read", "lending.document.upload", "lending.contract.sign"})
    void confirm_ShouldDenyOtherScopesBeforeSaga_WhenConfirmScopeIsMissing(String scope)
            throws Exception {
        MvcResult result = mockMvc.perform(confirmRequest(validBody())
                        .with(SecurityTestUtils.validCustomerJwt(scope)))
                .andExpect(status().isForbidden()).andReturn();

        assertError(result, "ACCESS_DENIED", "Access is denied.", false);
        then(confirmationPort).shouldHaveNoInteractions();
    }

    @Test
    void confirm_ShouldDenyOtherMethodsAndChildPaths_WhenOnlyConfirmScopeIsPresent()
            throws Exception {
        mockMvc.perform(get(DISBURSEMENT_PATH)
                        .with(SecurityTestUtils.validCustomerJwt(CONFIRM_SCOPE)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put(DISBURSEMENT_PATH)
                        .with(SecurityTestUtils.validCustomerJwt(CONFIRM_SCOPE)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(DISBURSEMENT_PATH + "/extra")
                        .with(SecurityTestUtils.validCustomerJwt(CONFIRM_SCOPE)))
                .andExpect(status().isForbidden());

        then(confirmationPort).shouldHaveNoInteractions();
    }

    /** The confirm scope must not open the read or the sign route. */
    @Test
    void confirm_ShouldNotOpenOtherRoutes_WhenOnlyConfirmScopeIsPresent() throws Exception {
        mockMvc.perform(readRequest().with(SecurityTestUtils.validCustomerJwt(CONFIRM_SCOPE)))
                .andExpect(status().isForbidden());
        mockMvc.perform(signRequest(validSignBody())
                        .with(SecurityTestUtils.validCustomerJwt(CONFIRM_SCOPE)))
                .andExpect(status().isForbidden());

        then(loadPort).shouldHaveNoInteractions();
        then(signingPort).shouldHaveNoInteractions();
        then(confirmationPort).shouldHaveNoInteractions();
    }

    /** The confirm path must use the same correlation rule as the read and sign paths. */
    @Test
    void confirm_ShouldReplaceTrace_WhenClientSendsAnotherUuidVersion() throws Exception {
        given(confirmationPort.confirm(any())).willReturn(acceptedResult(false));

        MvcResult result = mockMvc.perform(post(DISBURSEMENT_PATH)
                        .header("X-Correlation-ID", "dc922f8f-e9b8-16e9-99a8-b632058a1c18")
                        .header("X-Idempotency-Key", IDEMPOTENCY_KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(validBody())
                        .with(SecurityTestUtils.validCustomerJwt(CONFIRM_SCOPE)))
                .andExpect(status().isAccepted()).andReturn();

        String trace = result.getResponse().getHeader("X-Correlation-ID");
        UUID parsed = UUID.fromString(trace);
        assertThat(parsed.version()).isEqualTo(4);
        assertThat(parsed.variant()).isEqualTo(2);
        assertThat(objectMapper.readTree(result.getResponse().getContentAsString())
                .path("meta").path("correlationId").asText()).isEqualTo(trace);
    }

    /** Logs keep the fixed label and the safe code, never the amount or the key. */
    @Test
    void confirm_ShouldLogSafeClassificationWithoutPrivateInput(CapturedOutput output)
            throws Exception {
        String amount = "73190455";
        given(confirmationPort.confirm(any())).willThrow(new LoanApplicationRejectedException(
                LoanApplicationRejectedException.Reason.DISBURSEMENT_CONFIRMATION_INVALID));

        mockMvc.perform(authorizedConfirm("{\"approvedAmount\":" + amount + "}"))
                .andExpect(status().isConflict());
        mockMvc.perform(authorizedConfirm("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(requestWithoutKey())
                .andExpect(status().isBadRequest());

        assertThat(output.getAll())
                .contains(
                        "operation=CONFIRM_DISBURSEMENT",
                        "code=DISBURSEMENT_CONFIRMATION_INVALID",
                        "code=REQUEST_VALIDATION_FAILED",
                        "code=IDEMPOTENCY_KEY_REQUIRED",
                        "correlationId=" + CORRELATION_ID)
                .doesNotContain("SIGN_CONTRACT", amount, IDEMPOTENCY_KEY);
        assertThat(new ConfirmDisbursementRequest(73190455L).toString())
                .doesNotContain(amount)
                .contains("REDACTED");
    }

    static MockHttpServletRequestBuilder requestWithoutKey() {
        return post(DISBURSEMENT_PATH).header("X-Correlation-ID", CORRELATION_ID)
                .contentType(MediaType.APPLICATION_JSON).content(validBody())
                .with(SecurityTestUtils.validCustomerJwt(CONFIRM_SCOPE));
    }

    static MockHttpServletRequestBuilder confirmRequest(String body) {
        return post(DISBURSEMENT_PATH).header("X-Correlation-ID", CORRELATION_ID)
                .header("X-Idempotency-Key", IDEMPOTENCY_KEY)
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    static MockHttpServletRequestBuilder authorizedConfirm(String body) {
        return confirmRequest(body).with(SecurityTestUtils.validCustomerJwt(CONFIRM_SCOPE));
    }

    static String validBody() {
        return "{\"approvedAmount\":50000000}";
    }

    static ConfirmDisbursementResult acceptedResult(boolean replayed) {
        return new ConfirmDisbursementResult(APPLICATION_ID, TRANSACTION_ID,
                GetLoanApplicationResult.ApplicationStatus.DISBURSING, ACCEPTED_AT, replayed);
    }

    private void assertAccepted(MvcResult result, boolean replayed) throws Exception {
        JsonNode expected = objectMapper.readTree("""
                {
                  "data":{"loanApplicationId":"%s","disbursementTransactionId":"%s",
                          "applicationStatus":"DISBURSING","acceptedAt":"%s"},
                  "meta":{"correlationId":"%s","idempotencyReplayed":%s}
                }
                """.formatted(APPLICATION_ID, TRANSACTION_ID, ACCEPTED_AT, CORRELATION_ID,
                replayed));
        assertThat(objectMapper.readTree(result.getResponse().getContentAsString()))
                .isEqualTo(expected);
        assertThat(result.getResponse().getContentType())
                .startsWith(MediaType.APPLICATION_JSON_VALUE);
        assertThat(result.getResponse().getHeader("X-Correlation-ID")).isEqualTo(CORRELATION_ID);
        assertThat(result.getResponse().getHeader("X-Idempotency-Replayed"))
                .isEqualTo(String.valueOf(replayed));
    }
}
