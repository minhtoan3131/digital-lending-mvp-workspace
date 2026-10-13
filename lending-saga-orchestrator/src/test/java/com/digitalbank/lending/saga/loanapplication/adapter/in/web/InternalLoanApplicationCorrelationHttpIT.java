package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

import com.digitalbank.lending.saga.AbstractSagaRandomPortIT;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationResult;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationUseCase;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationNotFoundException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractResult;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractUseCase;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Protects the single correlation header contract over a real HTTP connection.
 *
 * <p>The real servlet filter, controller, and error handler write the response.
 * Controlled use cases and a test JWT decoder isolate header behavior from
 * business processing and Keycloak. These tests do not write business rows.</p>
 *
 * <p>Reading only the first response header can hide duplicates. Each assertion
 * therefore checks all values received from the embedded HTTP server.</p>
 */
class InternalLoanApplicationCorrelationHttpIT extends AbstractSagaRandomPortIT {

    private static final UUID APPLICATION_ID =
            UUID.fromString("dc922f8f-e9b8-46e9-99a8-b632058a1c18");
    private static final String CORRELATION_ID = "11111111-1111-4111-8111-111111111111";
    private static final String SERVICE_TOKEN = "test-service-token";
    private static final Instant TIME = Instant.parse("2026-08-21T03:00:00Z");

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean(name = "sagaJwtDecoder")
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private GetLoanApplicationUseCase getUseCase;

    @MockitoBean
    private SignLoanContractUseCase signUseCase;

    @BeforeEach
    void configureResponses() {
        Jwt jwt = Jwt.withTokenValue(SERVICE_TOKEN)
                .header("alg", "RS256")
                .subject("service-account-lending-bff-gateway")
                .audience(List.of("lending-saga-orchestrator"))
                .claim("azp", "lending-bff-gateway")
                .claim("scope", "lending.saga.invoke")
                .build();
        given(jwtDecoder.decode(SERVICE_TOKEN)).willReturn(jwt);
        given(getUseCase.get(any())).willReturn(new GetLoanApplicationResult(
                APPLICATION_ID, "CONSUMER_CASH_LOAN_V1", 50_000_000L, 50_000_000L,
                "VND", 24, "Local HTTP fixture", LoanApplicationStatus.APPROVED,
                false, TIME, TIME, null));
        given(signUseCase.sign(any())).willReturn(
                new SignLoanContractResult(APPLICATION_ID, "1.0", true, TIME));
    }

    /** Successful reads and signatures must not append a second filter-owned header. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"GET", "POST"})
    void response_ShouldContainOneCorrelationHeader_WhenOperationSucceeds(String method)
            throws Exception {
        HttpResponse<String> response = send(method);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().allValues("X-Correlation-ID"))
                .containsExactly(CORRELATION_ID);
        var body = objectMapper.readTree(response.body());
        assertThat(body.get("loanApplicationId").asText()).isEqualTo(APPLICATION_ID.toString());
    }

    /** Error metadata and the single response header must carry the same trace ID. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"GET", "POST"})
    void response_ShouldContainOneCorrelationHeader_WhenApplicationIsNotFound(String method)
            throws Exception {
        given(getUseCase.get(any())).willThrow(new LoanApplicationNotFoundException());
        given(signUseCase.sign(any())).willThrow(new LoanApplicationNotFoundException());

        HttpResponse<String> response = send(method);

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.headers().allValues("X-Correlation-ID"))
                .containsExactly(CORRELATION_ID);
        var body = objectMapper.readTree(response.body());
        assertThat(body.path("error").path("code").asText()).isEqualTo("RESOURCE_NOT_FOUND");
        assertThat(body.path("meta").path("correlationId").asText()).isEqualTo(CORRELATION_ID);
    }

    /** Sends one bounded local request and closes the client after consuming the response. */
    private HttpResponse<String> send(String method) throws Exception {
        String path = "/internal/v1/loan-applications/" + APPLICATION_ID;
        if ("POST".equals(method)) {
            path += "/contract-signatures";
        }
        HttpRequest.Builder request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(5))
                .header("Authorization", "Bearer " + SERVICE_TOKEN)
                .header("X-Correlation-ID", CORRELATION_ID)
                .header("X-Customer-Subject", "customer-user-001")
                .header("X-Customer-Cif-Code", "CIF000001");
        if ("POST".equals(method)) {
            request.header("Content-Type", "application/json").POST(
                    HttpRequest.BodyPublishers.ofString("""
                            {"contractVersion":"1.0","otpCode":"123456"}
                            """));
        } else {
            request.GET();
        }
        try (HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3)).build()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }
}
