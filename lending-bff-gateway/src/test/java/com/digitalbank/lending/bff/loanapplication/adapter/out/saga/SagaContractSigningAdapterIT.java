package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.bff.foundation.context.RequestContext;
import com.digitalbank.lending.bff.loanapplication.application.ContractSigningUnavailableException;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationRejectedException;
import com.digitalbank.lending.bff.loanapplication.application.SignLoanContractCommand;
import com.digitalbank.lending.bff.loanapplication.application.SignLoanContractService;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.SocketPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * Protects the exact signing request, checked results, no-retry policy, and
 * absence of sensitive data from application failures and captured output.
 */
@ExtendWith(OutputCaptureExtension.class)
class SagaContractSigningAdapterIT extends SagaLoanApplicationAdapterTestSupport {

    private static final Instant SIGNED_AT = Instant.parse("2026-08-19T10:05:00Z");
    private static final String OTP = "012345";

    private SignLoanContractService service(Duration timeout) {
        return new SignLoanContractService(
                new SagaContractSigningAdapter(client(timeout), tokenProvider, reader()));
    }

    private static SignLoanContractCommand command() {
        return new SignLoanContractCommand(context(), APPLICATION_ID, "1.0", OTP);
    }

    private static ObjectNode signBody(String version) {
        ObjectNode body = JSON.createObjectNode();
        body.put("loanApplicationId", APPLICATION_ID.toString());
        body.put("contractVersion", version);
        body.put("contractSigned", true);
        body.put("contractSignedAt", SIGNED_AT.toString());
        return body;
    }

    /** The adapter must preserve a leading OTP zero and send only the two allowed fields. */
    @Test
    void sign_ShouldSendExactPostAndMapPersistedResult_WhenSagaConfirms() throws Exception {
        server.enqueue(jsonResponse(200, signBody("1.0").toString()));

        var result = service(Duration.ofSeconds(2)).sign(command());

        assertThat(result.loanApplicationId()).isEqualTo(APPLICATION_ID);
        assertThat(result.contractVersion()).isEqualTo("1.0");
        assertThat(result.contractSigned()).isTrue();
        assertThat(result.contractSignedAt()).isEqualTo(SIGNED_AT);
        var request = server.takeRequest(1, TimeUnit.SECONDS);
        assertTrustedHeaders(request);
        assertThat(request.getMethod()).isEqualTo("POST");
        assertThat(request.getPath()).isEqualTo(
                "/internal/v1/loan-applications/" + APPLICATION_ID + "/contract-signatures");
        assertThat(request.getHeader("Content-Type")).isEqualTo("application/json");
        JsonNode body = JSON.readTree(request.getBody().readUtf8());
        assertThat(body.size()).isEqualTo(2);
        assertThat(body.get("contractVersion").isTextual()).isTrue();
        assertThat(body.get("contractVersion").textValue()).isEqualTo("1.0");
        assertThat(body.get("otpCode").isTextual()).isTrue();
        assertThat(body.get("otpCode").textValue()).isEqualTo(OTP);
        assertNoSecondRequest();
    }

    @Test
    void sign_ShouldPreserveExactVersion_WhenVersionHasLeadingZero() throws Exception {
        server.enqueue(jsonResponse(200, signBody("01.0").toString()));
        var input = new SignLoanContractCommand(context(), APPLICATION_ID, "01.0", OTP);

        var result = service(Duration.ofSeconds(2)).sign(input);

        assertThat(result.contractVersion()).isEqualTo("01.0");
        var request = server.takeRequest(1, TimeUnit.SECONDS);
        assertThat(JSON.readTree(request.getBody().readUtf8()).get("contractVersion").textValue())
                .isEqualTo("01.0");
    }

    /** A replay response has the same contract and must retain the original signing time. */
    @Test
    void sign_ShouldKeepPersistedTime_WhenSagaReturnsSameVersionReplay() {
        server.enqueue(jsonResponse(200, signBody("1.0").toString()));
        server.enqueue(jsonResponse(200, signBody("1.0").toString()));
        var useCase = service(Duration.ofSeconds(2));

        var first = useCase.sign(command());
        var repeated = useCase.sign(command());

        assertThat(repeated).isEqualTo(first);
        assertThat(repeated.contractSignedAt()).isEqualTo(SIGNED_AT);
        assertThat(server.getRequestCount()).isEqualTo(2);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("badSignBodies")
    void sign_ShouldSignalUnavailable_WhenSuccessDoesNotConfirmRequest(String label, String body) {
        server.enqueue(jsonResponse(200, body));

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).sign(command()))
                .isInstanceOf(ContractSigningUnavailableException.class)
                .hasMessage("The service is temporarily unavailable.")
                .hasNoCause();
    }

    static Stream<Arguments> badSignBodies() {
        ObjectNode missing = signBody("1.0");
        missing.remove("contractSignedAt");
        return Stream.of(
                Arguments.of("empty", ""),
                Arguments.of("html", "<html>PRIVATE</html>"),
                Arguments.of("missing field", missing.toString()),
                Arguments.of("unsigned", signBody("1.0").put("contractSigned", false).toString()),
                Arguments.of("null boolean", signBody("1.0").putNull("contractSigned").toString()),
                Arguments.of("string boolean", signBody("1.0")
                        .put("contractSigned", "true").toString()),
                Arguments.of("different version", signBody("2.0").toString()),
                Arguments.of("numeric version", signBody("1.0")
                        .put("contractVersion", 1.0).toString()),
                Arguments.of("wrong id", signBody("1.0").put("loanApplicationId",
                        "44444444-4444-4444-8444-444444444444").toString()),
                Arguments.of("invalid time", signBody("1.0")
                        .put("contractSignedAt", "bad").toString()),
                Arguments.of("null time", signBody("1.0").putNull("contractSignedAt").toString()),
                Arguments.of("extra OTP", signBody("1.0").put("otpCode", OTP).toString()),
                Arguments.of("success envelope", JSON.createObjectNode()
                        .set("data", signBody("1.0")).toString()),
                Arguments.of("trailing object", signBody("1.0") + " {}"),
                Arguments.of("duplicate key", signBody("1.0").toString().replace(
                        "\"contractSigned\":true",
                        "\"contractSigned\":true,\"contractSigned\":false")));
    }

    @ParameterizedTest(name = "case {index}")
    @ValueSource(strings = {"missing", "mismatch", "duplicate", "media", "status"})
    void sign_ShouldSignalUnavailable_WhenHeadersOrStatusAreInvalid(String variant) {
        MockResponse response = jsonResponse(200, signBody("1.0").toString());
        switch (variant) {
            case "missing" -> response.removeHeader("X-Correlation-ID");
            case "mismatch" -> response.setHeader("X-Correlation-ID", "wrong");
            case "duplicate" -> response.addHeader("X-Correlation-ID", CORRELATION_ID);
            case "media" -> response.setHeader("Content-Type", "text/html");
            case "status" -> response.setResponseCode(202);
            default -> throw new IllegalArgumentException("Unsupported variant");
        }
        server.enqueue(response);

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).sign(command()))
                .isInstanceOf(ContractSigningUnavailableException.class);
    }

    @ParameterizedTest(name = "case {index}")
    @CsvSource({
            "400, REQUEST_VALIDATION_FAILED, false",
            "400, REQUEST_UNKNOWN_FIELD, false",
            "404, RESOURCE_NOT_FOUND, false",
            "409, APPLICATION_STATE_CONFLICT, false",
            "409, CONCURRENT_UPDATE_CONFLICT, true",
            "422, OTP_VERIFICATION_FAILED, false"
    })
    void sign_ShouldMapRejection_WhenErrorSignalsAgree(int status, String code, boolean retry) {
        server.enqueue(errorResponse(status, code, retry));

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).sign(command()))
                .isInstanceOfSatisfying(LoanApplicationRejectedException.class,
                        failure -> assertThat(failure.reason())
                                .isEqualTo(LoanApplicationRejectedException.Reason.valueOf(code)))
                .hasNoCause()
                .hasMessageNotContaining("Raw backend");
    }

    @ParameterizedTest(name = "case {index}")
    @CsvSource({
            "500, RESOURCE_NOT_FOUND, false",
            "400, APPLICATION_STATE_CONFLICT, false",
            "404, REQUEST_VALIDATION_FAILED, false",
            "404, REQUEST_UNKNOWN_FIELD, false",
            "400, CONCURRENT_UPDATE_CONFLICT, true",
            "409, OTP_VERIFICATION_FAILED, false",
            "422, OTP_VERIFICATION_FAILED, true",
            "409, CONCURRENT_UPDATE_CONFLICT, false",
            "409, UNKNOWN_CODE, false",
            "401, AUTHENTICATION_REQUIRED, false",
            "403, ACCESS_DENIED, false"
    })
    void sign_ShouldFailSafely_WhenErrorIsInconsistent(int status, String code, boolean retry) {
        server.enqueue(errorResponse(status, code, retry));

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).sign(command()))
                .isInstanceOf(ContractSigningUnavailableException.class)
                .hasNoCause();
    }

    @ParameterizedTest(name = "case {index}")
    @ValueSource(strings = {"header", "meta", "retryType", "shape"})
    void sign_ShouldSignalUnavailable_WhenErrorEnvelopeIsInvalid(String variant) {
        ObjectNode body = errorBody("OTP_VERIFICATION_FAILED", false);
        MockResponse response = jsonResponse(422, body.toString());
        switch (variant) {
            case "header" -> response.removeHeader("X-Correlation-ID");
            case "meta" -> ((ObjectNode) body.get("meta")).put("correlationId", "wrong");
            case "retryType" -> ((ObjectNode) body.get("error")).put("retryable", "false");
            case "shape" -> body.remove("error");
            default -> throw new IllegalArgumentException("Unsupported variant");
        }
        response.setBody(body.toString());
        server.enqueue(response);

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).sign(command()))
                .isInstanceOf(ContractSigningUnavailableException.class);
    }

    /** A spare success response makes any hidden retry observable. */
    @ParameterizedTest(name = "case {index}")
    @ValueSource(strings = {"headers", "body"})
    void sign_ShouldNotRetry_WhenSagaResponseTimesOut(String phase) throws Exception {
        MockResponse response = jsonResponse(200, signBody("1.0").toString());
        if (phase.equals("headers")) {
            response.setHeadersDelay(600, TimeUnit.MILLISECONDS);
        } else {
            response.setBodyDelay(600, TimeUnit.MILLISECONDS);
        }
        server.enqueue(response);
        server.enqueue(jsonResponse(200, signBody("1.0").toString()));

        assertThatThrownBy(() -> service(Duration.ofMillis(200)).sign(command()))
                .isInstanceOf(ContractSigningUnavailableException.class)
                .hasNoCause();
        assertThat(server.takeRequest(1, TimeUnit.SECONDS)).isNotNull();
        assertNoSecondRequest();
    }

    @ParameterizedTest(name = "case {index}")
    @CsvSource({"500, INTERNAL_PROCESSING_ERROR", "503, SERVICE_TEMPORARILY_UNAVAILABLE"})
    void sign_ShouldNotRetry_WhenSagaReturns5xx(int status, String code) throws Exception {
        server.enqueue(errorResponse(status, code, true).setHeader("Retry-After", "0"));
        server.enqueue(jsonResponse(200, signBody("1.0").toString()));

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).sign(command()))
                .isInstanceOf(ContractSigningUnavailableException.class);
        assertThat(server.takeRequest(1, TimeUnit.SECONDS)).isNotNull();
        assertNoSecondRequest();
    }

    @Test
    void sign_ShouldNotRetry_WhenConnectionDropsAfterRequest() throws Exception {
        server.enqueue(new MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST));
        server.enqueue(jsonResponse(200, signBody("1.0").toString()));

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).sign(command()))
                .isInstanceOf(ContractSigningUnavailableException.class)
                .hasNoCause();
        assertThat(server.takeRequest(1, TimeUnit.SECONDS)).isNotNull();
        assertNoSecondRequest();
    }

    @Test
    void sign_ShouldNotFollowRedirect_WhenSagaReturnsAnotherLocation() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(307)
                .setHeader("Location", server.url("/another-target").toString()));
        server.enqueue(jsonResponse(200, signBody("1.0").toString()));

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).sign(command()))
                .isInstanceOf(ContractSigningUnavailableException.class);
        assertThat(server.takeRequest(1, TimeUnit.SECONDS)).isNotNull();
        assertNoSecondRequest();
    }

    /** Safe failures must not carry either input OTP or private downstream messages. */
    @Test
    void sign_ShouldKeepSensitiveDataOutOfFailureAndOutput_WhenSagaRejects(CapturedOutput output) {
        ObjectNode body = errorBody("OTP_VERIFICATION_FAILED", false);
        ((ObjectNode) body.get("error")).put("message", "PRIVATE_BACKEND " + OTP);
        server.enqueue(jsonResponse(422, body.toString()));

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).sign(command()))
                .isInstanceOf(LoanApplicationRejectedException.class)
                .hasNoCause()
                .hasMessageNotContaining(OTP)
                .hasMessageNotContaining("PRIVATE_BACKEND");
        assertThat(command().toString()).contains("otpCode=REDACTED")
                .doesNotContain(OTP, "customer-user-001", "CIF000001");
        assertThat(output.getAll()).doesNotContain(
                OTP, "PRIVATE_BACKEND", "bff-service-token", "\"otpCode\"");
    }

    @Test
    void sign_ShouldKeepRawMalformedBodyOutOfOutput_WhenSagaLeaksData(CapturedOutput output) {
        server.enqueue(jsonResponse(500, "PRIVATE_BACKEND " + OTP));

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).sign(command()))
                .isInstanceOf(ContractSigningUnavailableException.class)
                .hasNoCause()
                .hasMessageNotContaining(OTP)
                .hasMessageNotContaining("PRIVATE_BACKEND");
        assertThat(output.getAll()).doesNotContain(OTP, "PRIVATE_BACKEND", "bff-service-token");
    }

    @Test
    void sign_ShouldStopBeforeHttp_WhenServiceTokenIsUnavailable() {
        var adapter = new SagaContractSigningAdapter(client(Duration.ofSeconds(2)), target -> {
            throw new ServiceTokenUnavailableException(target, "PRIVATE token failure");
        }, reader());

        assertThatThrownBy(() -> adapter.sign(command()))
                .isInstanceOf(ContractSigningUnavailableException.class)
                .hasNoCause()
                .hasMessageNotContaining("PRIVATE");
        assertThat(server.getRequestCount()).isZero();
    }

    @ParameterizedTest(name = "case {index}")
    @CsvSource({
            "1, 012345",
            "1.0.0, 012345",
            "123456789012345.0, 012345",
            "1.0, 12345",
            "1.0, 1234567",
            "1.0, ABCDEF"
    })
    void command_ShouldRejectInvalidFormat_WhenInputIsInvalid(String version, String otp) {
        assertThatThrownBy(() -> new SignLoanContractCommand(
                context(), APPLICATION_ID, version, otp))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(server.getRequestCount()).isZero();
    }

    @Test
    void command_ShouldRejectInvalidCorrelationBeforeHttp_WhenContextIdIsNotCanonical() {
        RequestContext wrongContext = new RequestContext(
                "not-a-uuid", SUBMITTED_AT, context().customerIdentity());

        assertThatThrownBy(() -> new SignLoanContractCommand(
                wrongContext, APPLICATION_ID, "1.0", OTP))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(server.getRequestCount()).isZero();
    }
}
