package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationQuery;
import com.digitalbank.lending.bff.loanapplication.application
        .GetLoanApplicationResult.ApplicationStatus;
import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationService;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationQueryTimeoutException;
import com.digitalbank.lending.bff.loanapplication.application
        .LoanApplicationQueryUnavailableException;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationRejectedException;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenUnavailableException;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenTarget;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import okhttp3.mockwebserver.MockResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.client.RestClient;

/**
 * Protects the read wire contract and safe failure behavior through the real
 * application service, adapter, parser, and local HTTP boundary.
 */
class SagaLoanApplicationQueryAdapterIT extends SagaLoanApplicationAdapterTestSupport {

    private GetLoanApplicationService service(Duration timeout) {
        return new GetLoanApplicationService(
                new SagaLoanApplicationQueryAdapter(client(timeout), tokenProvider, reader()));
    }

    private static GetLoanApplicationQuery query() {
        return new GetLoanApplicationQuery(context(), APPLICATION_ID);
    }

    /** Approved amounts must be preserved, not copied from requestedAmount. */
    @Test
    void get_ShouldSendTrustedGetAndMapView_WhenSagaReturnsValidApplication() throws Exception {
        server.enqueue(jsonResponse(200, queryBody().toString()));

        var result = service(Duration.ofSeconds(2)).get(query());

        assertThat(result.loanApplicationId()).isEqualTo(APPLICATION_ID);
        assertThat(result.productCode()).isEqualTo("CONSUMER_CASH_LOAN_V1");
        assertThat(result.requestedAmount()).isEqualTo(50_000_000L);
        assertThat(result.approvedAmount()).isEqualTo(40_000_000L);
        assertThat(result.currency()).isEqualTo("VND");
        assertThat(result.termMonths()).isEqualTo(24);
        assertThat(result.loanPurpose()).isEqualTo("Personal expenses");
        assertThat(result.applicationStatus()).isEqualTo(ApplicationStatus.APPROVED);
        assertThat(result.contractSigned()).isFalse();
        assertThat(result.submittedAt()).isEqualTo(SUBMITTED_AT);
        assertThat(result.updatedAt()).isEqualTo(UPDATED_AT);
        assertThat(result.disbursementTransactionId()).isNull();

        var request = server.takeRequest(1, TimeUnit.SECONDS);
        assertTrustedHeaders(request);
        assertThat(request.getMethod()).isEqualTo("GET");
        assertThat(request.getPath()).isEqualTo("/internal/v1/loan-applications/" + APPLICATION_ID);
        assertThat(request.getBodySize()).isZero();
        assertNoSecondRequest();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING_EVALUATION", "MANUAL_REVIEW", "REJECTED"})
    void get_ShouldKeepNullAmount_WhenStateHasNoApproval(String status) {
        ObjectNode body = queryBody();
        body.put("applicationStatus", status);
        body.putNull("approvedAmount");
        server.enqueue(jsonResponse(200, body.toString()));

        var result = service(Duration.ofSeconds(2)).get(query());

        assertThat(result.approvedAmount()).isNull();
        assertThat(result.applicationStatus()).isEqualTo(ApplicationStatus.valueOf(status));
        assertThat(result.contractSigned()).isFalse();
    }

    @Test
    void get_ShouldPreserveSignedFlag_WhenApprovedApplicationIsSigned() {
        ObjectNode body = queryBody().put("contractSigned", true);
        server.enqueue(jsonResponse(200, body.toString()));

        assertThat(service(Duration.ofSeconds(2)).get(query()).contractSigned()).isTrue();
    }

    /**
     * Protects the link between the confirm and read views: once the customer has confirmed a
     * disbursement, the read view passes on the transaction ID that Saga returns.
     */
    @ParameterizedTest
    @ValueSource(strings = {"DISBURSING", "DISBURSED", "DISBURSEMENT_FAILED"})
    void get_ShouldMapDisbursementTransactionId_WhenCustomerConfirmedDisbursement(String status) {
        ObjectNode body = queryBody().put("applicationStatus", status).put("contractSigned", true)
                .put("disbursementTransactionId", DISBURSEMENT_ID.toString());
        server.enqueue(jsonResponse(200, body.toString()));

        var result = service(Duration.ofSeconds(2)).get(query());

        assertThat(result.applicationStatus()).isEqualTo(ApplicationStatus.valueOf(status));
        assertThat(result.disbursementTransactionId()).isEqualTo(DISBURSEMENT_ID);
    }

    @ParameterizedTest
    @CsvSource({"10000000, 6", "100000000, 36"})
    void get_ShouldAcceptAmountBoundaries_WhenValuesAreValid(long amount, int term) {
        ObjectNode body = queryBody().put("requestedAmount", amount).put("approvedAmount", amount);
        body.put("termMonths", term);
        server.enqueue(jsonResponse(200, body.toString()));

        var result = service(Duration.ofSeconds(2)).get(query());

        assertThat(result.requestedAmount()).isEqualTo(amount);
        assertThat(result.approvedAmount()).isEqualTo(amount);
        assertThat(result.termMonths()).isEqualTo(term);
    }

    /** One broken rule is sufficient to block a success response. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("badSuccessBodies")
    void get_ShouldSignalUnavailable_WhenSuccessIsUnusable(String label, String body) {
        server.enqueue(jsonResponse(200, body));

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).get(query()))
                .isInstanceOf(LoanApplicationQueryUnavailableException.class)
                .hasMessage("The service is temporarily unavailable.")
                .hasNoCause();
    }

    static Stream<Arguments> badSuccessBodies() {
        ObjectNode missing = queryBody();
        missing.remove("contractSigned");
        ObjectNode missingNullable = queryBody();
        missingNullable.remove("approvedAmount");
        return Stream.of(
                Arguments.of("empty", ""),
                Arguments.of("html", "<html>Internal error</html>"),
                Arguments.of("missing boolean", missing.toString()),
                Arguments.of("missing nullable field", missingNullable.toString()),
                Arguments.of("extra private field", queryBody()
                        .put("cifCode", "PRIVATE").toString()),
                Arguments.of("wrong id", queryBody().put("loanApplicationId",
                        "44444444-4444-4444-8444-444444444444").toString()),
                Arguments.of("invalid id", queryBody().put("loanApplicationId", "bad").toString()),
                Arguments.of("wrong product", queryBody().put("productCode", "OTHER").toString()),
                Arguments.of("wrong currency", queryBody().put("currency", "USD").toString()),
                Arguments.of("unknown status", queryBody()
                        .put("applicationStatus", "OTHER").toString()),
                Arguments.of("approved without amount", queryBody()
                        .putNull("approvedAmount").toString()),
                Arguments.of("pending with amount", queryBody()
                        .put("applicationStatus", "PENDING_EVALUATION").toString()),
                Arguments.of("pending signed", queryBody().put("applicationStatus", "MANUAL_REVIEW")
                        .putNull("approvedAmount").put("contractSigned", true).toString()),
                Arguments.of("string amount", queryBody()
                        .put("requestedAmount", "50000000").toString()),
                Arguments.of("amount over long range", queryBody().put("requestedAmount",
                        new java.math.BigInteger("9223372036854775808")).toString()),
                Arguments.of("fractional amount", queryBody().put("requestedAmount", 50_000_000.5)
                        .toString()),
                Arguments.of("amount below minimum", queryBody().put("requestedAmount", 9_999_999)
                        .toString()),
                Arguments.of("amount above maximum", queryBody().put("approvedAmount", 100_000_001)
                        .toString()),
                Arguments.of("boolean null", queryBody().putNull("contractSigned").toString()),
                Arguments.of("boolean string", queryBody()
                        .put("contractSigned", "false").toString()),
                Arguments.of("invalid term", queryBody().put("termMonths", 7).toString()),
                Arguments.of("untrimmed purpose", queryBody()
                        .put("loanPurpose", " purpose ").toString()),
                Arguments.of("blank purpose", queryBody().put("loanPurpose", " ").toString()),
                Arguments.of("long purpose", queryBody()
                        .put("loanPurpose", "x".repeat(101)).toString()),
                Arguments.of("invalid time", queryBody().put("updatedAt", "bad").toString()),
                Arguments.of("time not UTC", queryBody()
                        .put("updatedAt", "2026-08-19T11:00:00+01:00").toString()),
                Arguments.of("time reversed", queryBody().put("updatedAt", "2026-08-18T09:00:00Z")
                        .toString()),
                Arguments.of("approved with disbursement", queryBody()
                        .put("disbursementTransactionId", DISBURSEMENT_ID.toString()).toString()),
                Arguments.of("disbursed without disbursement", queryBody()
                        .put("applicationStatus", "DISBURSED").put("contractSigned", true)
                        .toString()),
                Arguments.of("invalid disbursement id", queryBody()
                        .put("applicationStatus", "DISBURSED").put("contractSigned", true)
                        .put("disbursementTransactionId", "bad").toString()),
                Arguments.of("trailing object", queryBody() + " {}"),
                Arguments.of("duplicate key", queryBody().toString().replace(
                        "\"contractSigned\":false",
                        "\"contractSigned\":false,\"contractSigned\":true")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "mismatch", "duplicate", "media", "status"})
    void get_ShouldSignalUnavailable_WhenResponseHeadersOrStatusAreInvalid(String variant) {
        MockResponse response = jsonResponse(200, queryBody().toString());
        switch (variant) {
            case "missing" -> response.removeHeader("X-Correlation-ID");
            case "mismatch" -> response.setHeader("X-Correlation-ID", "wrong");
            case "duplicate" -> response.addHeader("X-Correlation-ID", CORRELATION_ID);
            case "media" -> response.setHeader("Content-Type", "text/html");
            case "status" -> response.setResponseCode(202);
            default -> throw new IllegalArgumentException("Unsupported variant");
        }
        server.enqueue(response);

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).get(query()))
                .isInstanceOf(LoanApplicationQueryUnavailableException.class);
    }

    @ParameterizedTest
    @CsvSource({"400, REQUEST_VALIDATION_FAILED", "404, RESOURCE_NOT_FOUND"})
    void get_ShouldMapSafeRejection_WhenEntireErrorContractMatches(int status, String code) {
        server.enqueue(errorResponse(status, code, false));

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).get(query()))
                .isInstanceOfSatisfying(LoanApplicationRejectedException.class,
                        failure -> assertThat(failure.reason())
                                .isEqualTo(LoanApplicationRejectedException.Reason.valueOf(code)))
                .hasNoCause()
                .hasMessageNotContaining("Raw backend");
    }

    @ParameterizedTest
    @CsvSource({
            "500, RESOURCE_NOT_FOUND, false",
            "404, RESOURCE_NOT_FOUND, true",
            "404, UNKNOWN_CODE, false",
            "409, APPLICATION_STATE_CONFLICT, false",
            "503, SERVICE_TEMPORARILY_UNAVAILABLE, true",
            "500, INTERNAL_PROCESSING_ERROR, true",
            "401, AUTHENTICATION_REQUIRED, false",
            "403, ACCESS_DENIED, false"
    })
    void get_ShouldSignalUnavailable_WhenErrorCannotBeUsed(int status, String code, boolean retry) {
        server.enqueue(errorResponse(status, code, retry));

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).get(query()))
                .isInstanceOf(LoanApplicationQueryUnavailableException.class)
                .hasNoCause();
    }

    @ParameterizedTest
    @ValueSource(strings = {"header", "meta", "retryType", "time", "details", "shape", "html"})
    void get_ShouldSignalUnavailable_WhenErrorEnvelopeIsInvalid(String variant) {
        ObjectNode body = errorBody("RESOURCE_NOT_FOUND", false);
        MockResponse response = jsonResponse(404, body.toString());
        switch (variant) {
            case "header" -> response.setHeader("X-Correlation-ID", "wrong");
            case "meta" -> ((ObjectNode) body.get("meta")).put("correlationId", "wrong");
            case "retryType" -> ((ObjectNode) body.get("error")).put("retryable", "false");
            case "time" -> ((ObjectNode) body.get("meta")).put("timestamp", "bad");
            case "details" -> ((ObjectNode) body.get("error")).putArray("details").add("PRIVATE");
            case "shape" -> body.remove("meta");
            case "html" -> response.setBody("<html>PRIVATE</html>");
            default -> throw new IllegalArgumentException("Unsupported variant");
        }
        if (!variant.equals("html")) {
            response.setBody(body.toString());
        }
        server.enqueue(response);

        assertThatThrownBy(() -> service(Duration.ofSeconds(2)).get(query()))
                .isInstanceOf(LoanApplicationQueryUnavailableException.class)
                .hasNoCause();
    }

    /** Header and body delays both test the configured real HTTP read policy. */
    @ParameterizedTest
    @ValueSource(strings = {"headers", "body"})
    void get_ShouldSignalTimeoutWithoutRetry_WhenSagaIsSlow(String phase) throws Exception {
        MockResponse response = jsonResponse(200, queryBody().toString());
        if (phase.equals("headers")) {
            response.setHeadersDelay(600, TimeUnit.MILLISECONDS);
        } else {
            response.setBodyDelay(600, TimeUnit.MILLISECONDS);
        }
        server.enqueue(response);
        server.enqueue(jsonResponse(200, queryBody().toString()));

        assertThatThrownBy(() -> service(Duration.ofMillis(200)).get(query()))
                .isInstanceOf(LoanApplicationQueryTimeoutException.class)
                .hasNoCause();
        assertThat(server.takeRequest(1, TimeUnit.SECONDS)).isNotNull();
        assertNoSecondRequest();
    }

    /** Deterministic failure injection avoids unreliable unreachable-IP tests. */
    @Test
    void get_ShouldDistinguishConnectionFailureFromTimeout_WhenTransportFails() {
        RestClient refused = RestClient.builder().baseUrl(server.url("/").toString())
                .requestFactory((uri, method) -> {
                    throw new ConnectException("Connection refused");
                }).build();
        var unavailable = new SagaLoanApplicationQueryAdapter(refused, tokenProvider, reader());
        assertThatThrownBy(() -> unavailable.load(query()))
                .isInstanceOf(LoanApplicationQueryUnavailableException.class);

        RestClient timedOut = RestClient.builder().baseUrl(server.url("/").toString())
                .requestFactory((uri, method) -> {
                    throw new SocketTimeoutException("Connection timed out");
                }).build();
        var timeout = new SagaLoanApplicationQueryAdapter(timedOut, tokenProvider, reader());
        assertThatThrownBy(() -> timeout.load(query()))
                .isInstanceOf(LoanApplicationQueryTimeoutException.class);
        assertThat(server.getRequestCount()).isZero();
    }

    @Test
    void get_ShouldSignalUnavailableWithoutHttp_WhenServiceTokenCannotBeObtained() {
        var adapter = new SagaLoanApplicationQueryAdapter(client(Duration.ofSeconds(2)), target -> {
            throw new ServiceTokenUnavailableException(
                    ServiceTokenTarget.SAGA, "PRIVATE token failure");
        }, reader());

        assertThatThrownBy(() -> adapter.load(query()))
                .isInstanceOf(LoanApplicationQueryUnavailableException.class)
                .hasNoCause()
                .hasMessageNotContaining("PRIVATE");
        assertThat(server.getRequestCount()).isZero();
    }

    @Test
    void get_ShouldRejectInvalidIdBeforeHttp_WhenApplicationUuidIsNotV4() {
        assertThatThrownBy(() -> new GetLoanApplicationQuery(
                context(), UUID.fromString("33333333-3333-1333-8333-333333333333")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(server.getRequestCount()).isZero();
    }
}
