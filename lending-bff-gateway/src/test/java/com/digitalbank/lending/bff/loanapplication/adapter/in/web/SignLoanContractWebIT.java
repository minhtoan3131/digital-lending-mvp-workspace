package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.bff.loanapplication.application.ContractSigningUnavailableException;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationRejectedException;
import com.digitalbank.lending.bff.loanapplication.application.SignLoanContractCommand;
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
import org.junit.jupiter.params.provider.CsvSource;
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

/**
 * Protects public signing input, response shaping, authorization, and OTP privacy.
 * Saga signing rules are represented as port outcomes, not reimplemented here.
 */
@ExtendWith(OutputCaptureExtension.class)
class SignLoanContractWebIT extends AbstractLoanApplicationWebIT {

    /** Valid version text and leading-zero OTP values must reach the port unchanged. */
    @ParameterizedTest(name = "case {index}")
    @CsvSource({"1.0,123456", "1.00,012345", "01.0,654321", "12345678901234.0,000001"})
    void sign_ShouldPreserveExactInputAndPublicResult_WhenRequestIsValid(
            String version,
            String otpCode) throws Exception {
        given(signingPort.sign(any())).willReturn(signedResult(version));
        String body = """
                {"contractVersion":"%s","otpCode":"%s"}
                """.formatted(version, otpCode);

        MvcResult result = mockMvc.perform(authorizedSign(body)
                        .header("X-Customer-Subject", "untrusted-subject")
                        .header("X-Customer-Cif-Code", "UNTRUSTED")
                        .queryParam("cifCode", "UNTRUSTED"))
                .andExpect(status().isOk()).andReturn();
        assertSignature(result, version, RESPONSE_AT);

        ArgumentCaptor<SignLoanContractCommand> captor =
                ArgumentCaptor.forClass(SignLoanContractCommand.class);
        then(signingPort).should().sign(captor.capture());
        SignLoanContractCommand command = captor.getValue();
        assertThat(command.loanApplicationId()).isEqualTo(APPLICATION_ID);
        assertThat(command.contractVersion()).isEqualTo(version);
        assertThat(command.otpCode()).isEqualTo(otpCode);
        assertThat(command.requestContext().correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(command.requestContext().customerIdentity().subject())
                .isEqualTo("customer-user-001");
        assertThat(command.requestContext().customerIdentity().cifCode()).isEqualTo("CIF000001");
        assertThat(command.requestContext().customerIdentity().scopes())
                .containsExactly("lending.contract.sign");
        then(loadPort).shouldHaveNoInteractions();
    }

    /** A returned existing signature keeps its business time but gets new response metadata. */
    @Test
    void sign_ShouldKeepSigningTimeAndRefreshMetadata_WhenSagaReturnsExistingSignature()
            throws Exception {
        given(signingPort.sign(any())).willReturn(signedResult("1.0"));
        MvcResult first = mockMvc.perform(authorizedSign(validSignBody()))
                .andExpect(status().isOk()).andReturn();
        assertSignature(first, "1.0", RESPONSE_AT);

        Instant nextResponseTime = RESPONSE_AT.plusSeconds(20);
        given(clock.instant()).willReturn(nextResponseTime);
        MvcResult replay = mockMvc.perform(authorizedSign(validSignBody()))
                .andExpect(status().isOk()).andReturn();
        assertSignature(replay, "1.0", nextResponseTime);
        then(loadPort).shouldHaveNoInteractions();
    }

    @ParameterizedTest(name = "case {index}")
    @MethodSource("invalidBodies")
    void sign_ShouldRejectInvalidBodyBeforeSaga_WhenPublicInputIsMalformed(String body)
            throws Exception {
        MvcResult result = mockMvc.perform(authorizedSign(body))
                .andExpect(status().isBadRequest()).andReturn();
        assertError(result, "REQUEST_VALIDATION_FAILED", "The request is invalid.", false);
        then(signingPort).shouldHaveNoInteractions();
        then(loadPort).shouldHaveNoInteractions();
    }

    static Stream<String> invalidBodies() {
        return Stream.of(
                "", "null", "[]", "123", "{", "{}",
                "{\"otpCode\":\"123456\"}",
                "{\"contractVersion\":\"1.0\"}",
                "{\"contractVersion\":null,\"otpCode\":\"123456\"}",
                "{\"contractVersion\":\"1.0\",\"otpCode\":null}",
                "{\"contractVersion\":\"\",\"otpCode\":\"123456\"}",
                "{\"contractVersion\":\" 1.0\",\"otpCode\":\"123456\"}",
                "{\"contractVersion\":\"1.0 \",\"otpCode\":\"123456\"}",
                "{\"contractVersion\":\"1\",\"otpCode\":\"123456\"}",
                "{\"contractVersion\":\"1.0.0\",\"otpCode\":\"123456\"}",
                "{\"contractVersion\":\"123456789012345.0\",\"otpCode\":\"123456\"}",
                "{\"contractVersion\":1.0,\"otpCode\":\"123456\"}",
                "{\"contractVersion\":true,\"otpCode\":\"123456\"}",
                "{\"contractVersion\":{},\"otpCode\":\"123456\"}",
                "{\"contractVersion\":\"1.0\",\"otpCode\":123456}",
                "{\"contractVersion\":\"1.0\",\"otpCode\":true}",
                "{\"contractVersion\":\"1.0\",\"otpCode\":[]}",
                "{\"contractVersion\":\"1.0\",\"otpCode\":\"\"}",
                "{\"contractVersion\":\"1.0\",\"otpCode\":\"12345\"}",
                "{\"contractVersion\":\"1.0\",\"otpCode\":\"1234567\"}",
                "{\"contractVersion\":\"1.0\",\"otpCode\":\"65432A\"}",
                "{\"contractVersion\":\"1.0\",\"otpCode\":\" 123456\"}",
                "{\"contractVersion\":\"1.0\",\"otpCode\":\"１２３４５６\"}",
                "{\"contractVersion\":\"1.0\",\"otpCode\":\"123456\",\"otpCode\":\"654321\"}",
                "{\"contractVersion\":\"1.0\",\"contractVersion\":\"2.0\",\"otpCode\":\"123456\"}",
                validSignBody() + " {}",
                validSignBody() + " true");
    }

    /** Public requests cannot assign fields owned by backend processing. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "approvedAmount",
            "applicationStatus",
            "contractSigned",
            "customerSubject",
            "cifCode",
            "feeAmount",
            "feeTransactionId",
            "coreTraceNo",
            "operationId",
            "disbursementTransactionId",
            "executionStatus"
    })
    void sign_ShouldRejectBackendOwnedFieldWithoutCallingSaga(String field) throws Exception {
        String body = """
            {"contractVersion":"1.0","otpCode":"123456","%s":"untrusted"}
            """.formatted(field);
        MvcResult result = mockMvc.perform(authorizedSign(body))
                .andExpect(status().isBadRequest()).andReturn();
        assertError(result, "REQUEST_UNKNOWN_FIELD",
                "The request contains an unsupported field.", false);
        then(signingPort).shouldHaveNoInteractions();
        then(loadPort).shouldHaveNoInteractions();
    }

    @ParameterizedTest(name = "case {index}")
    @ValueSource(strings = {"not-a-uuid", "1-1-4-8-1",
            "dc922f8f-e9b8-16e9-99a8-b632058a1c18",
            "dc922f8f-e9b8-46e9-79a8-b632058a1c18",
            "DC922F8F-E9B8-46E9-99A8-B632058A1C18"})
    void sign_ShouldRejectInvalidPathBeforeSaga_WhenIdIsNotCanonicalVersionFour(String rawId)
            throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/loan-applications/" + rawId
                        + "/contract-signatures")
                        .header("X-Correlation-ID", CORRELATION_ID)
                        .contentType(MediaType.APPLICATION_JSON).content(validSignBody())
                        .with(SecurityTestUtils.validCustomerJwt("lending.contract.sign")))
                .andExpect(status().isBadRequest()).andReturn();
        assertError(result, "REQUEST_VALIDATION_FAILED", "The request is invalid.", false);
        then(signingPort).shouldHaveNoInteractions();
    }

    @ParameterizedTest(name = "case {index}")
    @MethodSource("rejections")
    void sign_ShouldMapExactBusinessError_WhenSagaRejectsSigning(
            LoanApplicationRejectedException.Reason reason,
            int httpStatus,
            String code,
            String message,
            boolean retryable) throws Exception {
        given(signingPort.sign(any())).willThrow(new LoanApplicationRejectedException(reason));
        MvcResult result = mockMvc.perform(authorizedSign(validSignBody()))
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
                Arguments.of(LoanApplicationRejectedException.Reason.RESOURCE_NOT_FOUND,
                        404, "RESOURCE_NOT_FOUND", "The requested resource was not found.", false),
                Arguments.of(LoanApplicationRejectedException.Reason.APPLICATION_STATE_CONFLICT,
                        409, "APPLICATION_STATE_CONFLICT",
                        "The application is not in a valid state for this operation.", false),
                Arguments.of(LoanApplicationRejectedException.Reason.CONCURRENT_UPDATE_CONFLICT,
                        409, "CONCURRENT_UPDATE_CONFLICT",
                        "The application was updated by another request.", true),
                Arguments.of(LoanApplicationRejectedException.Reason.OTP_VERIFICATION_FAILED,
                        422, "OTP_VERIFICATION_FAILED", "The OTP could not be verified.", false));
    }

    /** Unavailability has an uncertain outcome: do not issue another POST or a recovery GET. */
    @Test
    void sign_ShouldReturn503WithoutRetry_WhenSigningResultIsUnavailable() throws Exception {
        given(signingPort.sign(any())).willThrow(new ContractSigningUnavailableException());
        MvcResult result = mockMvc.perform(authorizedSign(validSignBody()))
                .andExpect(status().isServiceUnavailable()).andReturn();
        assertError(result, "SERVICE_TEMPORARILY_UNAVAILABLE",
                "The service is temporarily unavailable.", true);
        then(signingPort).should().sign(any());
        then(loadPort).shouldHaveNoInteractions();
    }

    @Test
    void sign_ShouldReturnNewAuthenticationCode_WhenTokenIsMissing() throws Exception {
        MvcResult result = mockMvc.perform(signRequest(validSignBody()))
                .andExpect(status().isUnauthorized()).andReturn();
        assertError(result, "AUTHENTICATION_REQUIRED", "Authentication is required.", false);
        then(signingPort).shouldHaveNoInteractions();
    }

    /** Both invalid and expired token failures must use the scoped Bearer error handler. */
    @ParameterizedTest(name = "case {index}")
    @ValueSource(strings = {"invalid-token", "expired-token"})
    void sign_ShouldHideTokenFailureDetails_WhenBearerTokenIsRejected(
            String token) throws Exception {
        if (token.equals("expired-token")) {
            given(jwtDecoder.decode(token)).willThrow(new JwtValidationException(
                    "Private token expiry details", List.of(new OAuth2Error("invalid_token"))));
        } else {
            given(jwtDecoder.decode(token))
                    .willThrow(new BadJwtException("Private signature error"));
        }
        MvcResult result = mockMvc.perform(signRequest(validSignBody())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized()).andReturn();
        assertError(result, "AUTHENTICATION_REQUIRED", "Authentication is required.", false);
        then(signingPort).shouldHaveNoInteractions();
    }

    @ParameterizedTest(name = "case {index}")
    @ValueSource(strings = {"lending.application.read", "lending.application.submit",
            "lending.dashboard.read", "lending.document.upload"})
    void sign_ShouldDenyOtherScopesBeforeSaga_WhenSignScopeIsMissing(
            String scope) throws Exception {
        MvcResult result = mockMvc.perform(signRequest(validSignBody())
                        .with(SecurityTestUtils.validCustomerJwt(scope)))
                .andExpect(status().isForbidden()).andReturn();
        assertError(result, "ACCESS_DENIED", "Access is denied.", false);
        then(signingPort).shouldHaveNoInteractions();
    }

    /** A read/sign token must not gain submission permission through a broad route rule. */
    @ParameterizedTest(name = "case {index}")
    @ValueSource(strings = {"lending.application.read", "lending.contract.sign"})
    void submit_ShouldKeepLegacyForbiddenContract_WhenOnlyReadOrSignScopeIsPresent(String scope)
            throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/loan-applications")
                        .header("X-Correlation-ID", CORRELATION_ID)
                        .contentType(MediaType.APPLICATION_JSON).content("{}")
                        .with(SecurityTestUtils.validCustomerJwt(scope)))
                .andExpect(status().isForbidden()).andReturn();
        assertThat(objectMapper.readTree(result.getResponse().getContentAsString())
                .path("error").path("code").asText()).isEqualTo("FORBIDDEN");
        then(submissionPort).shouldHaveNoInteractions();
        then(signingPort).shouldHaveNoInteractions();
        then(loadPort).shouldHaveNoInteractions();
    }

    @Test
    void sign_ShouldDenyOtherMethodsAndChildPaths_WhenOnlySignScopeIsPresent() throws Exception {
        mockMvc.perform(get(SIGN_PATH)
                        .with(SecurityTestUtils.validCustomerJwt("lending.contract.sign")))
                .andExpect(status().isForbidden());
        mockMvc.perform(put(SIGN_PATH)
                        .with(SecurityTestUtils.validCustomerJwt("lending.contract.sign")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(SIGN_PATH + "/extra")
                        .with(SecurityTestUtils.validCustomerJwt("lending.contract.sign")))
                .andExpect(status().isForbidden());
        then(signingPort).shouldHaveNoInteractions();
        then(loadPort).shouldHaveNoInteractions();
    }

    /** The sign path must use the same correlation rule as the read path. */
    @Test
    void sign_ShouldReplaceTrace_WhenClientSendsAnotherUuidVersion() throws Exception {
        given(signingPort.sign(any())).willReturn(signedResult("1.0"));
        MvcResult result = mockMvc.perform(post(SIGN_PATH)
                        .header("X-Correlation-ID", "dc922f8f-e9b8-16e9-99a8-b632058a1c18")
                        .contentType(MediaType.APPLICATION_JSON).content(validSignBody())
                        .with(SecurityTestUtils.validCustomerJwt("lending.contract.sign")))
                .andExpect(status().isOk()).andReturn();
        String trace = result.getResponse().getHeader("X-Correlation-ID");
        UUID parsed = UUID.fromString(trace);
        assertThat(parsed.version()).isEqualTo(4);
        assertThat(parsed.variant()).isEqualTo(2);
        assertThat(objectMapper.readTree(result.getResponse().getContentAsString())
                .path("meta").path("correlationId").asText()).isEqualTo(trace);
        ArgumentCaptor<SignLoanContractCommand> captor =
                ArgumentCaptor.forClass(SignLoanContractCommand.class);
        then(signingPort).should().sign(captor.capture());
        assertThat(captor.getValue().requestContext().correlationId()).isEqualTo(trace);
    }

    /**
     * Verifies that validation and JSON failures log only safe classification.
     */
    @Test
    void sign_ShouldLogSafeClassificationWithoutRejectedInput(CapturedOutput output)
            throws Exception {
        String invalidText = "{\"contractVersion\":\"1.0\",\"otpCode\":\"65432A\"}";
        MvcResult validation = mockMvc.perform(authorizedSign(invalidText))
                .andExpect(status().isBadRequest()).andReturn();
        assertError(validation, "REQUEST_VALIDATION_FAILED", "The request is invalid.", false);

        String unknownFieldName = "PRIVATE-UNKNOWN-FIELD-MARKER";
        String unknownField = """
            {"contractVersion":"1.0","otpCode":"654321","%s":true}
            """.formatted(unknownFieldName);
        MvcResult parsing = mockMvc.perform(authorizedSign(unknownField))
                .andExpect(status().isBadRequest()).andReturn();
        assertError(parsing, "REQUEST_UNKNOWN_FIELD",
                "The request contains an unsupported field.", false);

        assertThat(output.getAll())
                .contains(
                        "operation=SIGN_CONTRACT",
                        "code=REQUEST_VALIDATION_FAILED",
                        "code=REQUEST_UNKNOWN_FIELD",
                        "correlationId=" + CORRELATION_ID)
                .doesNotContain(
                        "65432A",
                        "654321",
                        unknownFieldName,
                        invalidText,
                        unknownField);
        assertThat(new SignLoanContractRequest("private-input", "654321").toString())
                .doesNotContain("private-input", "654321")
                .contains("REDACTED");
        then(signingPort).shouldHaveNoInteractions();
        then(loadPort).shouldHaveNoInteractions();
    }

    @Test
    void sign_ShouldHideOtp_WhenSagaRejectsItsValue(CapturedOutput output) throws Exception {
        given(signingPort.sign(any())).willThrow(new LoanApplicationRejectedException(
                LoanApplicationRejectedException.Reason.OTP_VERIFICATION_FAILED));
        MvcResult result = mockMvc.perform(authorizedSign(
                        "{\"contractVersion\":\"1.0\",\"otpCode\":\"654321\"}"))
                .andExpect(status().isUnprocessableEntity()).andReturn();
        assertError(result, "OTP_VERIFICATION_FAILED", "The OTP could not be verified.", false);
        assertThat(output.getAll()).doesNotContain("654321");
    }

    private void assertSignature(
            MvcResult result,
            String version,
            Instant responseTime) throws Exception {
        JsonNode expected = objectMapper.readTree("""
                {
                  "data":{"loanApplicationId":"%s","contractVersion":"%s",
                          "contractSigned":true,"contractSignedAt":"%s"},
                  "meta":{"correlationId":"%s","timestamp":"%s"}
                }
                """.formatted(APPLICATION_ID, version, SIGNED_AT, CORRELATION_ID, responseTime));
        assertThat(objectMapper.readTree(result.getResponse().getContentAsString()))
                .isEqualTo(expected);
        assertThat(result.getResponse().getContentType())
                .startsWith(MediaType.APPLICATION_JSON_VALUE);
        assertThat(result.getResponse().getHeader("X-Correlation-ID")).isEqualTo(CORRELATION_ID);
        assertThat(result.getResponse().getHeader("X-Idempotency-Replayed")).isNull();
    }
}
