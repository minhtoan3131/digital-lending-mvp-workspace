package com.digitalbank.lending.saga.disbursement.adapter.out.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.disbursement.application.port.out.*;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenOperation;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.mockwebserver.SocketPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Checks how the adapter confirms bookings and rejections, and what it puts on the wire.
 */
class SimulatorCoreDisbursementAdapterTest {

    private static final String PATH = "/simulator/v1/core/transactions";
    private static final UUID CORE_TRACE_NO =
            UUID.fromString("6f1c2c1e-6a3e-4b8e-9d55-3c1f0d2f9a10");
    private static final UUID CORRELATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final String HOST_TRANSACTION_ID = "CORE-7d0f3b0a2c9e4f51";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final List<ServiceTokenOperation> askedOperations = new ArrayList<>();
    private MockWebServer server;

    @BeforeEach
    void startServer() throws Exception {
        server = new MockWebServer();
        server.start();
    }

    @AfterEach
    void stopServer() throws Exception {
        server.shutdown();
    }

    @Test
    void prepare_ShouldAskForCoreTokenAndReturnReady_WhenTokenIsAvailable() {
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2));

        CoreDisbursementPreparation result = adapter.prepare();

        assertThat(result).isInstanceOf(CoreDisbursementPreparation.Ready.class);
        assertThat(askedOperations).containsExactly(ServiceTokenOperation.CORE_DISBURSE);
        assertThat(server.getRequestCount()).isZero();
    }

    @Test
    void prepare_ShouldReturnUnavailable_WhenTokenIsNotAvailable() {
        ServiceTokenProvider failing = operation -> {
            throw new ServiceTokenUnavailableException("identity provider is down");
        };
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2), failing);

        CoreDisbursementPreparation result = adapter.prepare();

        assertThat(result).isEqualTo(new CoreDisbursementPreparation.Unavailable());
        assertThat(server.getRequestCount()).isZero();
    }

    @Test
    void send_ShouldSendExactOrderWithPreparedToken_WhenCoreBooksTheTransfer() throws Exception {
        server.enqueue(answer(200, answerBody(CORE_TRACE_NO.toString(), HOST_TRANSACTION_ID, "BOOKED")));
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2));
        PreparedCoreDisbursement prepared = prepared(adapter);

        adapter.send(prepared, request());

        RecordedRequest recorded = server.takeRequest();
        assertThat(recorded.getMethod()).isEqualTo("POST");
        assertThat(recorded.getPath()).isEqualTo(PATH);
        assertThat(recorded.getHeader("Authorization")).isEqualTo("Bearer core-token");
        assertThat(recorded.getHeader("X-Correlation-ID")).isEqualTo(CORRELATION_ID.toString());
        assertThat(recorded.getHeader("Content-Type")).contains("application/json");
        JsonNode body = JSON.readTree(recorded.getBody().readUtf8());
        assertThat(body.size()).isEqualTo(4);
        assertThat(body.get("clientTransactionRef").asText()).isEqualTo(CORE_TRACE_NO.toString());
        assertThat(body.get("creditAccountRef").asText()).isEqualTo("ACC-000001");
        assertThat(body.get("transactionAmount").isIntegralNumber()).isTrue();
        assertThat(body.get("transactionAmount").asLong()).isEqualTo(50_000_000L);
        assertThat(body.get("currencyCode").asText()).isEqualTo("704");
    }

    @Test
    void send_ShouldNotAskForTokenAgain_WhenOrderIsSent() {
        server.enqueue(answer(200, answerBody(CORE_TRACE_NO.toString(), HOST_TRANSACTION_ID, "BOOKED")));
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2));
        PreparedCoreDisbursement prepared = prepared(adapter);

        adapter.send(prepared, request());

        assertThat(askedOperations).hasSize(1);
    }

    @Test
    void send_ShouldReturnBooked_WhenAnswerIsValid() {
        server.enqueue(answer(200, answerBody(CORE_TRACE_NO.toString(), HOST_TRANSACTION_ID, "BOOKED")));
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2));

        CoreDisbursementResult result = adapter.send(prepared(adapter), request());

        assertThat(result).isEqualTo(new CoreDisbursementResult.Booked(HOST_TRANSACTION_ID));
    }

    @Test
    void send_ShouldReturnBooked_WhenAnswerHasAnExtraField() {
        server.enqueue(answer(200, """
                {"clientTransactionRef":"%s","hostTransactionId":"%s","transactionStatus":"BOOKED",
                 "bookedAt":"2026-11-21T08:30:00Z","futureField":"x"}
                """.formatted(CORE_TRACE_NO, HOST_TRANSACTION_ID)));
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2));

        CoreDisbursementResult result = adapter.send(prepared(adapter), request());

        assertThat(result).isEqualTo(new CoreDisbursementResult.Booked(HOST_TRANSACTION_ID));
    }

    @Test
    void sendAndCheck_ShouldReturnRejected_WhenTheSameTransferHasAValidRejection() {
        String body = rejectionBody(CORE_TRACE_NO.toString(), "\"ACCOUNT_CLOSED\"");
        server.enqueue(answer(200, body));
        server.enqueue(answer(200, body));
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2));

        assertThat(adapter.send(prepared(adapter), request()))
                .isEqualTo(new CoreDisbursementResult.Rejected("ACCOUNT_CLOSED"));
        assertThat(adapter.check(statusRequest()))
                .isEqualTo(new CoreDisbursementResult.Rejected("ACCOUNT_CLOSED"));
    }

    @ParameterizedTest(name = "[{index}] unknown for success answer: {0}")
    @MethodSource("invalidSuccessBodies")
    void send_ShouldReturnInvalidResponse_WhenSuccessAnswerDoesNotConfirmAnOutcome(String body) {
        server.enqueue(answer(200, body));
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2));

        CoreDisbursementResult result = adapter.send(prepared(adapter), request());

        assertThat(result).isEqualTo(unknown(CoreDisbursementUnknownReason.INVALID_RESPONSE));
    }

    static Stream<String> invalidSuccessBodies() {
        String trace = CORE_TRACE_NO.toString();
        return Stream.of(
                answerBody(trace, HOST_TRANSACTION_ID, "PENDING"),
                answerBody(trace, " ", "BOOKED"),
                answerBody(trace, "C".repeat(65), "BOOKED"),
                answerBody("22222222-2222-4222-8222-222222222222", HOST_TRANSACTION_ID, "BOOKED"),
                "{\"clientTransactionRef\":\"" + trace + "\",\"transactionStatus\":\"BOOKED\"}",
                rejectionBody("22222222-2222-4222-8222-222222222222", "\"ACCOUNT_CLOSED\""),
                "{\"clientTransactionRef\":\"" + trace + "\",\"transactionStatus\":\"REJECTED\"}",
                rejectionBody(trace, "null"),
                rejectionBody(trace, "\"   \""),
                rejectionBody(trace, "\"" + "C".repeat(33) + "\""),
                rejectionBody(trace, "123"),
                rejectionBody(trace, "true"),
                "",
                "{\"clientTransactionRef\":");
    }

    @ParameterizedTest(name = "[{index}] status {0} gives {1}")
    @CsvSource({
            "302, INVALID_RESPONSE",
            "400, PROVIDER_REJECTED",
            "401, PROVIDER_REJECTED",
            "403, PROVIDER_REJECTED",
            "404, PROVIDER_REJECTED",
            "500, PROVIDER_ERROR",
            "503, PROVIDER_ERROR"
    })
    void send_ShouldReturnUnknown_WhenCoreReturnsAnErrorStatus(
            int status,
            CoreDisbursementUnknownReason reason) {
        String body = rejectionBody(CORE_TRACE_NO.toString(), "\"ACCOUNT_CLOSED\"");
        server.enqueue(answer(status, body));
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2));

        CoreDisbursementResult result = adapter.send(prepared(adapter), request());

        assertThat(result).isEqualTo(unknown(reason));
    }

    @Test
    void send_ShouldReturnTimeout_WhenCoreDoesNotAnswerInTime() {
        server.enqueue(new MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE));
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofMillis(200));

        CoreDisbursementResult result = adapter.send(prepared(adapter), request());

        assertThat(result).isEqualTo(unknown(CoreDisbursementUnknownReason.TIMEOUT));
    }

    @Test
    void send_ShouldReturnTransportFailure_WhenConnectionIsClosed() {
        server.enqueue(new MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START));
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2));

        CoreDisbursementResult result = adapter.send(prepared(adapter), request());

        assertThat(result).isEqualTo(unknown(CoreDisbursementUnknownReason.TRANSPORT_FAILURE));
    }

    @Test
    void send_ShouldReturnTransportFailure_WhenAnUnexpectedErrorHappens() {
        ClientHttpRequestFactory broken = (uri, method) -> {
            throw new IllegalStateException("unexpected");
        };
        SimulatorCoreDisbursementAdapter adapter = new SimulatorCoreDisbursementAdapter(
                RestClient.builder().baseUrl("http://localhost").requestFactory(broken).build(),
                operation -> validToken());

        CoreDisbursementResult result = adapter.send(prepared(adapter), request());

        assertThat(result).isEqualTo(unknown(CoreDisbursementUnknownReason.TRANSPORT_FAILURE));
    }

    @Test
    void send_ShouldThrowAndSendNothing_WhenPreparedObjectIsNotFromThisAdapter() {
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2));
        PreparedCoreDisbursement foreign = new PreparedCoreDisbursement() {
        };

        assertThatThrownBy(() -> adapter.send(foreign, request()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(server.getRequestCount()).isZero();
    }

    @Test
    void check_ShouldAskWithStoredTraceNoAndReadToken_WhenCalled() throws Exception {
        server.enqueue(answer(
                200, answerBody(CORE_TRACE_NO.toString(), HOST_TRANSACTION_ID, "BOOKED")));
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2));

        adapter.check(statusRequest());

        RecordedRequest recorded = server.takeRequest();
        assertThat(recorded.getMethod()).isEqualTo("GET");
        assertThat(recorded.getPath()).isEqualTo(PATH + "/" + CORE_TRACE_NO);
        assertThat(recorded.getHeader("Authorization")).isEqualTo("Bearer core-token");
        assertThat(recorded.getHeader("X-Correlation-ID")).isEqualTo(CORRELATION_ID.toString());
        assertThat(recorded.getBodySize()).isZero();
        assertThat(askedOperations).containsExactly(ServiceTokenOperation.CORE_STATUS_READ);
    }

    @Test
    void check_ShouldReturnBooked_WhenAnswerIsValid() {
        server.enqueue(answer(
                200, answerBody(CORE_TRACE_NO.toString(), HOST_TRANSACTION_ID, "BOOKED")));
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2));

        CoreDisbursementResult result = adapter.check(statusRequest());

        assertThat(result).isEqualTo(new CoreDisbursementResult.Booked(HOST_TRANSACTION_ID));
    }

    @ParameterizedTest(name = "[{index}] unknown for status answer: {0}")
    @MethodSource("invalidSuccessBodies")
    void check_ShouldReturnInvalidResponse_WhenSuccessAnswerDoesNotConfirmAnOutcome(String body) {
        server.enqueue(answer(200, body));
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2));

        CoreDisbursementResult result = adapter.check(statusRequest());

        assertThat(result).isEqualTo(unknown(CoreDisbursementUnknownReason.INVALID_RESPONSE));
    }

    @ParameterizedTest(name = "[{index}] status {0} gives {1}")
    @CsvSource({
            "404, NOT_FOUND",
            "302, INVALID_RESPONSE",
            "400, PROVIDER_REJECTED",
            "401, PROVIDER_REJECTED",
            "403, PROVIDER_REJECTED",
            "500, PROVIDER_ERROR",
            "503, PROVIDER_ERROR"
    })
    void check_ShouldReturnUnknown_WhenCoreReturnsAnErrorStatus(
            int status,
            CoreDisbursementUnknownReason reason) {
        String body = rejectionBody(CORE_TRACE_NO.toString(), "\"ACCOUNT_CLOSED\"");
        server.enqueue(answer(status, body));
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2));

        CoreDisbursementResult result = adapter.check(statusRequest());

        assertThat(result).isEqualTo(unknown(reason));
    }

    @Test
    void check_ShouldReturnTimeout_WhenCoreDoesNotAnswerInTime() {
        server.enqueue(new MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE));
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofMillis(200));

        CoreDisbursementResult result = adapter.check(statusRequest());

        assertThat(result).isEqualTo(unknown(CoreDisbursementUnknownReason.TIMEOUT));
    }

    @Test
    void check_ShouldReturnTransportFailure_WhenConnectionIsClosed() {
        // The HTTP client may send a GET again by itself, so every try gets a closed connection.
        for (int attempt = 0; attempt < 5; attempt++) {
            server.enqueue(new MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START));
        }
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2));

        CoreDisbursementResult result = adapter.check(statusRequest());

        assertThat(result).isEqualTo(unknown(CoreDisbursementUnknownReason.TRANSPORT_FAILURE));
    }

    @Test
    void check_ShouldReturnTokenUnavailableAndCallNothing_WhenTokenIsNotAvailable() {
        ServiceTokenProvider failing = operation -> {
            throw new ServiceTokenUnavailableException("identity provider is down");
        };
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2), failing);

        CoreDisbursementResult result = adapter.check(statusRequest());

        assertThat(result).isEqualTo(unknown(CoreDisbursementUnknownReason.TOKEN_UNAVAILABLE));
        assertThat(server.getRequestCount()).isZero();
    }

    @Test
    void check_ShouldReturnTransportFailure_WhenTokenProviderFailsUnexpectedly() {
        ServiceTokenProvider broken = operation -> {
            throw new IllegalStateException("unexpected");
        };
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2), broken);

        CoreDisbursementResult result = adapter.check(statusRequest());

        assertThat(result).isEqualTo(unknown(CoreDisbursementUnknownReason.TRANSPORT_FAILURE));
        assertThat(server.getRequestCount()).isZero();
    }

    @Test
    void check_ShouldThrowAndCallNothing_WhenRequestIsNull() {
        SimulatorCoreDisbursementAdapter adapter = adapter(Duration.ofSeconds(2));

        assertThatThrownBy(() -> adapter.check(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(server.getRequestCount()).isZero();
    }

    private SimulatorCoreDisbursementAdapter adapter(Duration readTimeout) {
        return adapter(readTimeout, operation -> {
            askedOperations.add(operation);
            return validToken();
        });
    }

    private SimulatorCoreDisbursementAdapter adapter(
            Duration readTimeout,
            ServiceTokenProvider tokenProvider) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(200))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        RestClient restClient = RestClient.builder()
                .baseUrl(server.url("/").toString())
                .requestFactory(requestFactory)
                .build();
        return new SimulatorCoreDisbursementAdapter(restClient, tokenProvider);
    }

    private static PreparedCoreDisbursement prepared(SimulatorCoreDisbursementAdapter adapter) {
        return ((CoreDisbursementPreparation.Ready) adapter.prepare()).prepared();
    }

    private static CoreDisbursementRequest request() {
        return new CoreDisbursementRequest(
                CORE_TRACE_NO,
                "ACC-000001",
                50_000_000L,
                CORRELATION_ID);
    }

    private static CoreStatusRequest statusRequest() {
        return new CoreStatusRequest(CORE_TRACE_NO, CORRELATION_ID);
    }

    private static ServiceToken validToken() {
        return new ServiceToken("core-token", "Bearer", Instant.parse("2026-08-07T01:00:00Z"));
    }

    private static CoreDisbursementResult unknown(CoreDisbursementUnknownReason reason) {
        return new CoreDisbursementResult.Unknown(reason);
    }

    private static String answerBody(String clientRef, String hostId, String status) {
        return """
                {"clientTransactionRef":"%s","hostTransactionId":"%s","transactionStatus":"%s",\
                "bookedAt":"2026-11-21T08:30:00Z"}
                """.formatted(clientRef, hostId, status);
    }

    private static String rejectionBody(String clientRef, String codeJson) {
        return """
                {"clientTransactionRef":"%s","transactionStatus":"REJECTED","rejectionCode":%s}
                """.formatted(clientRef, codeJson);
    }

    private static MockResponse answer(int status, String body) {
        return new MockResponse()
                .setResponseCode(status)
                .addHeader("Content-Type", "application/json")
                .setBody(body);
    }
}
