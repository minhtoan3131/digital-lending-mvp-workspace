package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.bff.foundation.context.CustomerIdentity;
import com.digitalbank.lending.bff.foundation.context.RequestContext;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenTarget;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Owns the local HTTP server and clients used by the read/sign boundary tests.
 * It never starts Spring Boot, Keycloak, Saga, Docker, or a database.
 */
abstract class SagaLoanApplicationAdapterTestSupport {

    static final UUID APPLICATION_ID = UUID.fromString("33333333-3333-4333-8333-333333333333");
    static final UUID DISBURSEMENT_ID = UUID.fromString("44444444-4444-4444-8444-444444444444");
    static final String CORRELATION_ID = "11111111-1111-4111-8111-111111111111";
    static final Instant SUBMITTED_AT = Instant.parse("2026-08-19T09:55:00Z");
    static final Instant UPDATED_AT = Instant.parse("2026-08-19T09:56:00Z");
    static final ObjectMapper JSON = new ObjectMapper();

    MockWebServer server;
    ServiceTokenTarget requestedTarget;
    final List<CloseableHttpClient> clients = new ArrayList<>();
    final ServiceTokenProvider tokenProvider = target -> {
        requestedTarget = target;
        return new ServiceToken(
                "bff-service-token", "Bearer", Instant.parse("2099-01-01T00:00:00Z"));
    };

    @BeforeEach
    void startServer() throws IOException {
        server = new MockWebServer();
        server.start();
        requestedTarget = null;
    }

    @AfterEach
    void closeResources() throws IOException {
        try {
            for (CloseableHttpClient client : clients) {
                client.close();
            }
        } finally {
            clients.clear();
            server.shutdown();
        }
    }

    /** Uses the production HTTP policy rather than a different test-only client. */
    RestClient client(Duration readTimeout) {
        CloseableHttpClient httpClient = SagaLoanApplicationHttpClientFactory.create(
                Duration.ofSeconds(1), readTimeout);
        clients.add(httpClient);
        return RestClient.builder()
                .baseUrl(server.url("/").toString())
                .requestFactory(new HttpComponentsClientHttpRequestFactory(httpClient))
                .build();
    }

    SagaLoanApplicationResponseReader reader() {
        return new SagaLoanApplicationResponseReader(JSON);
    }

    static RequestContext context() {
        return new RequestContext(
                CORRELATION_ID, SUBMITTED_AT,
                new CustomerIdentity("customer-user-001", "CIF000001", "ACCOUNT001", Set.of()));
    }

    static ObjectNode queryBody() {
        ObjectNode body = JSON.createObjectNode();
        body.put("loanApplicationId", APPLICATION_ID.toString());
        body.put("productCode", "CONSUMER_CASH_LOAN_V1");
        body.put("requestedAmount", 50_000_000L);
        body.put("approvedAmount", 40_000_000L);
        body.put("currency", "VND");
        body.put("termMonths", 24);
        body.put("loanPurpose", "Personal expenses");
        body.put("applicationStatus", "APPROVED");
        body.put("contractSigned", false);
        body.put("submittedAt", SUBMITTED_AT.toString());
        body.put("updatedAt", UPDATED_AT.toString());
        body.putNull("disbursementTransactionId");
        return body;
    }

    static MockResponse jsonResponse(int status, String body) {
        return new MockResponse().setResponseCode(status)
                .setHeader("Content-Type", "application/json")
                .setHeader("X-Correlation-ID", CORRELATION_ID)
                .setBody(body);
    }

    static ObjectNode errorBody(String code, boolean retryable) {
        ObjectNode body = JSON.createObjectNode();
        ObjectNode error = body.putObject("error");
        error.put("code", code);
        error.put("message", "Raw backend message must not be forwarded.");
        error.put("retryable", retryable);
        error.putArray("details");
        ObjectNode meta = body.putObject("meta");
        meta.put("correlationId", CORRELATION_ID);
        meta.put("timestamp", UPDATED_AT.toString());
        return body;
    }

    static MockResponse errorResponse(int status, String code, boolean retryable) {
        return jsonResponse(status, errorBody(code, retryable).toString());
    }

    void assertTrustedHeaders(RecordedRequest request) {
        assertThat(request).isNotNull();
        assertThat(request.getHeader("Authorization")).isEqualTo("Bearer bff-service-token");
        assertThat(request.getHeader("X-Customer-Subject")).isEqualTo("customer-user-001");
        assertThat(request.getHeader("X-Customer-Cif-Code")).isEqualTo("CIF000001");
        assertThat(request.getHeader("X-Correlation-ID")).isEqualTo(CORRELATION_ID);
        assertThat(request.getHeader("Accept")).isEqualTo("application/json");
        assertThat(request.getHeader("X-Idempotency-Key")).isNull();
        assertThat(requestedTarget).isEqualTo(ServiceTokenTarget.SAGA);
    }

    /** Observes the HTTP boundary after the first request, without Thread.sleep. */
    void assertNoSecondRequest() throws InterruptedException {
        assertThat(server.takeRequest(250, TimeUnit.MILLISECONDS)).isNull();
        assertThat(server.getRequestCount()).isEqualTo(1);
    }
}
