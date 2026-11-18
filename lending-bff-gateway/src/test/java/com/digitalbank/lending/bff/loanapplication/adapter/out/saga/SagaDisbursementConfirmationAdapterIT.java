package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.bff.foundation.context.RequestContext;
import com.digitalbank.lending.bff.loanapplication.application.ConfirmDisbursementCommand;
import com.digitalbank.lending.bff.loanapplication.application.ConfirmDisbursementService;
import com.digitalbank.lending.bff.loanapplication.application
        .DisbursementConfirmationUnavailableException;
import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationResult;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationRejectedException;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenTarget;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Stream;
import okhttp3.mockwebserver.MockResponse;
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
 * Protects the exact request to Saga, the checked {@code 202} result, the known rejections, the
 * rule that every other outcome is "unavailable", the no-retry rule, and the privacy of failures
 * and output.
 */
@ExtendWith(OutputCaptureExtension.class)
class SagaDisbursementConfirmationAdapterIT extends SagaLoanApplicationAdapterTestSupport {

    private static final String REPLAYED_HEADER = "X-Idempotency-Replayed";
    private static final UUID IDEMPOTENCY_KEY =
            UUID.fromString("55555555-5555-4555-8555-555555555555");
    private static final UUID TRANSACTION_ID =
            UUID.fromString("66666666-6666-4666-8666-666666666666");
    private static final Instant ACCEPTED_AT = Instant.parse("2026-11-17T10:40:00Z");
    private static final long APPROVED_AMOUNT = 40_000_000L;

    private ConfirmDisbursementService service(Duration timeout) {
        return service(timeout, tokenProvider);
    }

    private ConfirmDisbursementService service(Duration timeout, ServiceTokenProvider provider) {
        return new ConfirmDisbursementService(
                new SagaDisbursementConfirmationAdapter(client(timeout), provider, reader()));
    }

    private static ConfirmDisbursementCommand command() {
        RequestContext context = context();
        return new ConfirmDisbursementCommand(
                context, APPLICATION_ID, IDEMPOTENCY_KEY, APPROVED_AMOUNT);
    }

    private static ObjectNode acceptedBody(boolean replayed) {
        ObjectNode body = JSON.createObjectNode();
        ObjectNode data = body.putObject("data");
        data.put("loanApplicationId", APPLICATION_ID.toString());
        data.put("disbursementTransactionId", TRANSACTION_ID.toString());
        data.put("applicationStatus", "DISBURSING");
        data.put("acceptedAt", ACCEPTED_AT.toString());
        ObjectNode meta = body.putObject("meta");
        meta.put("correlationId", CORRELATION_ID);
        meta.put("idempotencyReplayed", replayed);
        return body;
    }

    private static MockResponse acceptedResponse(boolean replayed) {
        return jsonResponse(202, acceptedBody(replayed).toString())
                .setHeader(REPLAYED_HEADER, Boolean.toString(replayed));
    }

    private static String changedBody(Consumer<ObjectNode> change) {
        ObjectNode body = acceptedBody(false);
        change.accept(body);
        return body.toString();
    }

    private static ObjectNode data(ObjectNode body) {
        return (ObjectNode) body.get("data");
    }

    private static ObjectNode meta(ObjectNode body) {
        return (ObjectNode) body.get("meta");
    }

    /** The adapter must send the key, both customer headers and only the amount. */
    @Test
    void confirm_ShouldSendExactPostAndMapAcceptance_WhenSagaAccepts() throws Exception {
        server.enqueue(acceptedResponse(false));

        var result = service(Duration.ofSeconds(2)).confirm(command());

        assertThat(result.loanApplicationId()).isEqualTo(APPLICATION_ID);
        assertThat(result.disbursementTransactionId()).isEqualTo(TRANSACTION_ID);
        assertThat(result.applicationStatus())
                .isEqualTo(GetLoanApplicationResult.ApplicationStatus.DISBURSING);
        assertThat(result.acceptedAt()).isEqualTo(ACCEPTED_AT);
        assertThat(result.idempotencyReplayed()).isFalse();
        var request = server.takeRequest(1, TimeUnit.SECONDS);
        assertThat(request).isNotNull();
        assertThat(request.getMethod()).isEqualTo("POST");
        assertThat(request.getPath()).isEqualTo(
                "/internal/v1/loan-applications/" + APPLICATION_ID + "/disbursements");
        assertThat(request.getHeader("Authorization")).isEqualTo("Bearer bff-service-token");
        assertThat(request.getHeader("X-Correlation-ID")).isEqualTo(CORRELATION_ID);
        assertThat(request.getHeader("X-Idempotency-Key")).isEqualTo(IDEMPOTENCY_KEY.toString());
        assertThat(request.getHeader("X-Customer-Subject")).isEqualTo("customer-user-001");
        assertThat(request.getHeader("X-Customer-Cif-Code")).isEqualTo("CIF000001");
        assertThat(request.getHeader("Accept")).isEqualTo("application/json");
        assertThat(request.getHeader("Content-Type")).isEqualTo("application/json");
        assertThat(requestedTarget).isEqualTo(ServiceTokenTarget.SAGA);
        JsonNode body = JSON.readTree(request.getBody().readUtf8());
        assertThat(body.size()).isEqualTo(1);
        assertThat(body.get("approvedAmount").isIntegralNumber()).isTrue();
        assertThat(body.get("approvedAmount").longValue()).isEqualTo(APPROVED_AMOUNT);
        assertNoSecondRequest();
    }

    /** A replay carries the first answer. Only the replay flag changes. */
    @Test
    void confirm_ShouldKeepFirstAnswer_WhenSagaReplaysSameRequest() {
        server.enqueue(acceptedResponse(false));
        server.enqueue(acceptedResponse(true));
        var useCase = service(Duration.ofSeconds(2));

        var first = useCase.confirm(command());
        var replayed = useCase.confirm(command());

        assertThat(first.idempotencyReplayed()).isFalse();
        assertThat(replayed.idempotencyReplayed()).isTrue();
        assertThat(replayed.disbursementTransactionId()).isEqualTo(first.disbursementTransactionId());
        assertThat(replayed.acceptedAt()).isEqualTo(first.acceptedAt());
        assertThat(server.getRequestCount()).isEqualTo(2);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("badAcceptedBodies")
    void confirm_ShouldSignalUnavailable_WhenSuccessDoesNotMatchContract(
            String label,
            String body) {
        server.enqueue(jsonResponse(202, body).setHeader(REPLAYED_HEADER, "false"));

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).confirm(command()))
                .isInstanceOf(DisbursementConfirmationUnavailableException.class)
                .hasMessage("The service is temporarily unavailable.")
                .hasNoCause();
    }

    static Stream<Arguments> badAcceptedBodies() {
        return Stream.of(
                Arguments.of("empty", ""),
                Arguments.of("html", "<html>PRIVATE</html>"),
                Arguments.of("missing data", changedBody(body -> body.remove("data"))),
                Arguments.of("extra top field", changedBody(body -> body.put("error", "x"))),
                Arguments.of("missing time", changedBody(body -> data(body).remove("acceptedAt"))),
                Arguments.of("extra data field",
                        changedBody(body -> data(body).put("approvedAmount", 1L))),
                Arguments.of("disbursed status",
                        changedBody(body -> data(body).put("applicationStatus", "DISBURSED"))),
                Arguments.of("null status",
                        changedBody(body -> data(body).putNull("applicationStatus"))),
                Arguments.of("other application", changedBody(body -> data(body).put(
                        "loanApplicationId", "44444444-4444-4444-8444-444444444444"))),
                Arguments.of("transaction ID not v4", changedBody(body -> data(body).put(
                        "disbursementTransactionId", "66666666-6666-1666-8666-666666666666"))),
                Arguments.of("invalid time",
                        changedBody(body -> data(body).put("acceptedAt", "bad"))),
                Arguments.of("missing replay flag",
                        changedBody(body -> meta(body).remove("idempotencyReplayed"))),
                Arguments.of("string replay flag",
                        changedBody(body -> meta(body).put("idempotencyReplayed", "false"))),
                Arguments.of("other correlation ID", changedBody(body -> meta(body).put(
                        "correlationId", "22222222-2222-4222-8222-222222222222"))),
                Arguments.of("trailing object", acceptedBody(false) + " {}"),
                Arguments.of("duplicate key", acceptedBody(false).toString().replace(
                        "\"idempotencyReplayed\":false",
                        "\"idempotencyReplayed\":false,\"idempotencyReplayed\":true")));
    }

    @ParameterizedTest(name = "case {index}")
    @ValueSource(strings = {
            "missingReplay", "mismatchReplay", "duplicateReplay", "invalidReplay",
            "missingCorrelation", "wrongCorrelation", "duplicateCorrelation", "media",
            "status200", "status201"})
    void confirm_ShouldSignalUnavailable_WhenHeadersOrStatusAreInvalid(String variant) {
        MockResponse response = acceptedResponse(false);
        switch (variant) {
            case "missingReplay" -> response.removeHeader(REPLAYED_HEADER);
            case "mismatchReplay" -> response.setHeader(REPLAYED_HEADER, "true");
            case "duplicateReplay" -> response.addHeader(REPLAYED_HEADER, "false");
            case "invalidReplay" -> response.setHeader(REPLAYED_HEADER, "yes");
            case "missingCorrelation" -> response.removeHeader("X-Correlation-ID");
            case "wrongCorrelation" -> response.setHeader("X-Correlation-ID", "wrong");
            case "duplicateCorrelation" -> response.addHeader("X-Correlation-ID", CORRELATION_ID);
            case "media" -> response.setHeader("Content-Type", "text/html");
            case "status200" -> response.setResponseCode(200);
            case "status201" -> response.setResponseCode(201);
            default -> throw new IllegalArgumentException("Unsupported variant");
        }
        server.enqueue(response);

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).confirm(command()))
                .isInstanceOf(DisbursementConfirmationUnavailableException.class);
    }

    @ParameterizedTest(name = "case {index}")
    @CsvSource({
            "400, REQUEST_VALIDATION_FAILED, false",
            "400, REQUEST_UNKNOWN_FIELD, false",
            "400, IDEMPOTENCY_KEY_REQUIRED, false",
            "400, IDEMPOTENCY_KEY_INVALID, false",
            "404, RESOURCE_NOT_FOUND, false",
            "409, IDEMPOTENCY_PAYLOAD_CONFLICT, false",
            "409, APPLICATION_STATE_CONFLICT, false",
            "409, DISBURSEMENT_CONFIRMATION_INVALID, false",
            "409, CONCURRENT_UPDATE_CONFLICT, true"
    })
    void confirm_ShouldMapRejection_WhenErrorSignalsAgree(int status, String code, boolean retry) {
        server.enqueue(errorResponse(status, code, retry));

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).confirm(command()))
                .isInstanceOfSatisfying(LoanApplicationRejectedException.class,
                        failure -> assertThat(failure.reason())
                                .isEqualTo(LoanApplicationRejectedException.Reason.valueOf(code)))
                .hasNoCause()
                .hasMessageNotContaining("Raw backend");
        assertThat(server.getRequestCount()).isEqualTo(1);
    }

    /** Saga 500 and 503 are "unavailable", never passed on (Q5.1). Wrong pairs are not trusted. */
    @ParameterizedTest(name = "case {index}")
    @CsvSource({
            "500, INTERNAL_PROCESSING_ERROR, true",
            "503, SERVICE_TEMPORARILY_UNAVAILABLE, true",
            "401, AUTHENTICATION_REQUIRED, false",
            "403, ACCESS_DENIED, false",
            "422, OTP_VERIFICATION_FAILED, false",
            "409, UNKNOWN_CODE, false",
            "404, DISBURSEMENT_CONFIRMATION_INVALID, false",
            "400, IDEMPOTENCY_PAYLOAD_CONFLICT, false",
            "409, DISBURSEMENT_CONFIRMATION_INVALID, true",
            "409, CONCURRENT_UPDATE_CONFLICT, false"
    })
    void confirm_ShouldSignalUnavailable_WhenErrorIsNotAKnownPair(
            int status,
            String code,
            boolean retry) {
        server.enqueue(errorResponse(status, code, retry));

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).confirm(command()))
                .isInstanceOf(DisbursementConfirmationUnavailableException.class)
                .hasNoCause();
    }

    @ParameterizedTest(name = "case {index}")
    @ValueSource(strings = {"header", "meta", "retryType", "shape"})
    void confirm_ShouldSignalUnavailable_WhenErrorEnvelopeIsInvalid(String variant) {
        ObjectNode body = errorBody("DISBURSEMENT_CONFIRMATION_INVALID", false);
        MockResponse response = jsonResponse(409, body.toString());
        switch (variant) {
            case "header" -> response.removeHeader("X-Correlation-ID");
            case "meta" -> ((ObjectNode) body.get("meta")).put("correlationId", "wrong");
            case "retryType" -> ((ObjectNode) body.get("error")).put("retryable", "false");
            case "shape" -> body.remove("error");
            default -> throw new IllegalArgumentException("Unsupported variant");
        }
        response.setBody(body.toString());
        server.enqueue(response);

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).confirm(command()))
                .isInstanceOf(DisbursementConfirmationUnavailableException.class);
    }

    @Test
    void confirm_ShouldSignalUnavailableWithoutCallingSaga_WhenServiceTokenIsUnavailable() {
        ServiceTokenProvider failing = target -> {
            throw new ServiceTokenUnavailableException(target, "No token.");
        };

        assertThatThrownBy(() -> service(Duration.ofSeconds(2), failing).confirm(command()))
                .isInstanceOf(DisbursementConfirmationUnavailableException.class)
                .hasNoCause();
        assertThat(server.getRequestCount()).isZero();
    }

    /** A spare success response makes any hidden retry visible. */
    @ParameterizedTest(name = "case {index}")
    @ValueSource(strings = {"headers", "body"})
    void confirm_ShouldNotRetry_WhenSagaResponseTimesOut(String phase) throws Exception {
        MockResponse response = acceptedResponse(false);
        if (phase.equals("headers")) {
            response.setHeadersDelay(600, TimeUnit.MILLISECONDS);
        } else {
            response.setBodyDelay(600, TimeUnit.MILLISECONDS);
        }
        server.enqueue(response);
        server.enqueue(acceptedResponse(false));

        assertThatThrownBy(() -> service(Duration.ofMillis(200)).confirm(command()))
                .isInstanceOf(DisbursementConfirmationUnavailableException.class)
                .hasNoCause();
        assertThat(server.takeRequest(1, TimeUnit.SECONDS)).isNotNull();
        assertNoSecondRequest();
    }

    @ParameterizedTest(name = "case {index}")
    @CsvSource({"500, INTERNAL_PROCESSING_ERROR", "503, SERVICE_TEMPORARILY_UNAVAILABLE"})
    void confirm_ShouldNotRetry_WhenSagaReturns5xx(int status, String code) throws Exception {
        server.enqueue(errorResponse(status, code, true).setHeader("Retry-After", "0"));
        server.enqueue(acceptedResponse(false));

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).confirm(command()))
                .isInstanceOf(DisbursementConfirmationUnavailableException.class);
        assertThat(server.takeRequest(1, TimeUnit.SECONDS)).isNotNull();
        assertNoSecondRequest();
    }

    /** Failures and output must not hold downstream text, identity, the key or the service token. */
    @Test
    void confirm_ShouldKeepSensitiveDataOutOfFailureAndOutput_WhenSagaFails(
            CapturedOutput output) {
        server.enqueue(jsonResponse(500, "PRIVATE_BACKEND CIF000001"));

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).confirm(command()))
                .isInstanceOf(DisbursementConfirmationUnavailableException.class)
                .hasNoCause()
                .hasMessageNotContaining("PRIVATE_BACKEND");
        assertThat(output.getAll()).doesNotContain(
                "PRIVATE_BACKEND", "CIF000001", "customer-user-001", "bff-service-token",
                IDEMPOTENCY_KEY.toString());
    }
}
