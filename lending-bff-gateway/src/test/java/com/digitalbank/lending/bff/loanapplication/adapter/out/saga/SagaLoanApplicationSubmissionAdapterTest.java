package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.bff.foundation.context.CustomerIdentity;
import com.digitalbank.lending.bff.foundation.context.RequestContext;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationDocumentType;
import com.digitalbank.lending.bff.loanapplication.application.SubmitLoanApplicationCommand;
import com.digitalbank.lending.bff.loanapplication.application.SubmitLoanApplicationResult;
import com.digitalbank.lending.bff.loanapplication.application.SubmissionRejectedException;
import com.digitalbank.lending.bff.loanapplication.application.SubmissionUnavailableException;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenTarget;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.mockwebserver.SocketPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Protects the HTTP contract between BFF and Saga application submission.
 *
 * <p>The tests use a local HTTP server to verify the exact method, path,
 * service token, trusted headers, JSON body, success mapping, known error
 * mapping, response hardening, and the no-automatic-retry rule.</p>
 */
@ExtendWith(OutputCaptureExtension.class)
class SagaLoanApplicationSubmissionAdapterTest {

    private static final String CORRELATION_ID =
            "11111111-1111-4111-8111-111111111111";
    private static final UUID APPLICATION_ID = UUID.fromString(
            "33333333-3333-4333-8333-333333333333"
    );
    private static final Instant SUBMITTED_AT =
            Instant.parse("2026-07-29T10:15:30Z");

    private MockWebServer server;
    private ObjectMapper objectMapper;
    private ServiceTokenTarget requestedTokenTarget;

    private final ServiceTokenProvider tokenProvider = target -> {
        requestedTokenTarget = target;
        return new ServiceToken(
                "bff-service-token",
                "Bearer",
                Instant.now().plusSeconds(300)
        );
    };

    @BeforeEach
    void startServer() throws IOException {
        server = new MockWebServer();
        server.start();
        objectMapper = new ObjectMapper()
                .findAndRegisterModules()
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    @AfterEach
    void stopServer() throws IOException {
        server.shutdown();
    }

    /**
     * Verifies the exact outbound request and usable acceptance mapping.
     */
    @Test
    void submit_ShouldSendTrustedContractAndMapAcceptance_WhenSagaAccepts()
            throws Exception {
        server.enqueue(successResponse(false, "false"));

        SubmitLoanApplicationResult result = adapter().submit(command());

        assertThat(result.loanApplicationId()).isEqualTo(APPLICATION_ID);
        assertThat(result.applicationStatus())
                .isEqualTo(
                        SubmitLoanApplicationResult.ApplicationStatus
                                .PENDING_EVALUATION
                );
        assertThat(result.submittedAt()).isEqualTo(SUBMITTED_AT);
        assertThat(result.idempotencyReplayed()).isFalse();
        assertThat(requestedTokenTarget).isEqualTo(ServiceTokenTarget.SAGA);

        RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
        assertThat(request).isNotNull();
        assertThat(request.getMethod()).isEqualTo("POST");
        assertThat(request.getPath())
                .isEqualTo("/internal/v1/loan-applications");
        assertThat(request.getHeader("Authorization"))
                .isEqualTo("Bearer bff-service-token");
        assertThat(request.getHeader("X-Correlation-ID"))
                .isEqualTo(CORRELATION_ID);
        assertThat(request.getHeader("X-Idempotency-Key"))
                .isEqualTo("22222222-2222-4222-8222-222222222222");
        assertThat(request.getHeader("X-Customer-Subject"))
                .isEqualTo("customer-user-001");
        assertThat(request.getHeader("X-Customer-Cif-Code"))
                .isEqualTo("CIF000001");
        assertThat(request.getHeader("Authorization"))
                .doesNotContain("customer-token");

        JsonNode body = objectMapper.readTree(request.getBody().readUtf8());
        assertThat(body.path("productCode").asText())
                .isEqualTo("CONSUMER_CASH_LOAN_V1");
        assertThat(body.path("requestedAmount").asLong())
                .isEqualTo(50_000_000L);
        assertThat(body.path("documents").get(0).path("documentType").asText())
                .isEqualTo("INCOME_PROOF");
        assertThat(body.has("customerSubject")).isFalse();
        assertThat(body.has("cifCode")).isFalse();
        assertThat(server.getRequestCount()).isEqualTo(1);
    }

    /**
     * Verifies that replay is accepted only when header and body agree.
     */
    @Test
    void submit_ShouldMapReplay_WhenHeaderAndBodyAreTrue() {
        server.enqueue(successResponse(true, "true"));

        SubmitLoanApplicationResult result = adapter().submit(command());

        assertThat(result.idempotencyReplayed()).isTrue();
        assertThat(server.getRequestCount()).isEqualTo(1);
    }

    /**
     * Verifies that inconsistent replay signals are not exposed as success.
     */
    @Test
    void submit_ShouldSignalUnavailable_WhenReplaySignalsConflict() {
        server.enqueue(successResponse(true, "false"));

        assertThatThrownBy(() -> adapter().submit(command()))
                .isInstanceOf(
                        SubmissionUnavailableException.class
                )
                .hasMessageNotContaining("PENDING_EVALUATION");

        assertThat(server.getRequestCount()).isEqualTo(1);
    }

    /**
     * Verifies safe mapping of a known payload conflict.
     */
    @Test
    void submit_ShouldMapPayloadConflict_WhenSagaReturnsKnownError() {
        server.enqueue(errorResponse(
                409,
                "IDEMPOTENCY_PAYLOAD_CONFLICT"
        ));

        assertThatThrownBy(() -> adapter().submit(command()))
                .isInstanceOfSatisfying(
                        SubmissionRejectedException.class,
                        exception -> assertThat(exception.reason()).isEqualTo(
                                SubmissionRejectedException.Reason
                                        .IDEMPOTENCY_PAYLOAD_CONFLICT
                        )
                );

        assertThat(server.getRequestCount()).isEqualTo(1);
    }

    /**
     * Verifies that Retry-After is validated and preserved for in-progress.
     */
    @Test
    void submit_ShouldMapRetryAfter_WhenSagaIsStillProcessing() {
        MockResponse response = errorResponse(
                409,
                "IDEMPOTENCY_REQUEST_IN_PROGRESS"
        ).setHeader("Retry-After", "2");
        server.enqueue(response);

        assertThatThrownBy(() -> adapter().submit(command()))
                .isInstanceOfSatisfying(
                        SubmissionRejectedException.class,
                        exception -> {
                            assertThat(exception.reason()).isEqualTo(
                                    SubmissionRejectedException
                                            .Reason
                                            .IDEMPOTENCY_REQUEST_IN_PROGRESS
                            );
                            assertThat(exception.retryAfterSeconds())
                                    .isEqualTo(2);
                        }
                );

        assertThat(server.getRequestCount()).isEqualTo(1);
    }

    /**
     * Verifies that a malformed error becomes safe unavailability.
     */
    @Test
    void submit_ShouldSignalUnavailableWithoutRetry_WhenErrorIsMalformed() {
        server.enqueue(new MockResponse()
                .setResponseCode(500)
                .setHeader(
                        "Content-Type",
                        MediaType.APPLICATION_JSON_VALUE
                )
                .setBody("{raw-internal-error"));

        assertThatThrownBy(() -> adapter().submit(command()))
                .isInstanceOf(
                        SubmissionUnavailableException.class
                )
                .hasMessageNotContaining("{raw-internal-error");

        assertThat(server.getRequestCount()).isEqualTo(1);
    }

    /**
     * Verifies that a read timeout becomes safe unavailability without retry.
     */
    @Test
    void submit_ShouldSignalUnavailableWithoutRetry_WhenSagaTimesOut() {
        server.enqueue(new MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE));

        assertThatThrownBy(() ->
                adapter(Duration.ofMillis(100)).submit(command()))
                .isInstanceOf(SubmissionUnavailableException.class)
                .hasMessageNotContaining("timeout")
                .hasMessageNotContaining("Socket");

        assertThat(server.getRequestCount()).isEqualTo(1);
    }


    /**
     * Verifies that a raw Saga error is absent from both exception and logs.
     */
    @Test
    void submit_ShouldSignalUnavailableWithoutLeakingRawError(CapturedOutput output) {
        String rawInternalError =
                "RAW-SAGA-ERROR PRIVATE-ACCOUNT-MARKER constraint_name";
        server.enqueue(new MockResponse()
                .setResponseCode(500)
                .setHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .setBody(rawInternalError));

        assertThatThrownBy(() -> adapter().submit(command()))
                .isInstanceOf(SubmissionUnavailableException.class)
                .hasMessageNotContaining(rawInternalError)
                .hasMessageNotContaining("constraint_name");

        assertThat(output.getAll())
                .doesNotContain(rawInternalError)
                .doesNotContain("PRIVATE-ACCOUNT-MARKER")
                .doesNotContain("constraint_name");
        assertThat(server.getRequestCount()).isEqualTo(1);
    }





    private SagaLoanApplicationSubmissionAdapter adapter() {
        RestClient restClient = RestClient.builder()
                .baseUrl(server.url("/").toString())
                .build();
        return new SagaLoanApplicationSubmissionAdapter(
                restClient,
                tokenProvider,
                objectMapper
        );
    }

    private SagaLoanApplicationSubmissionAdapter adapter(Duration readTimeout) {
        SimpleClientHttpRequestFactory requestFactory =
                new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(200));
        requestFactory.setReadTimeout(readTimeout);

        RestClient restClient = RestClient.builder()
                .baseUrl(server.url("/").toString())
                .requestFactory(requestFactory)
                .build();
        return new SagaLoanApplicationSubmissionAdapter(
                restClient,
                tokenProvider,
                objectMapper);
    }


    private static SubmitLoanApplicationCommand command() {
        RequestContext context = new RequestContext(
                CORRELATION_ID,
                Instant.parse("2026-07-29T10:15:00Z"),
                new CustomerIdentity(
                        "customer-user-001",
                        "CIF000001",
                        "ACC-000001",
                        Set.of("lending.application.submit")
                )
        );

        return new SubmitLoanApplicationCommand(
                context,
                UUID.fromString(
                        "22222222-2222-4222-8222-222222222222"
                ),
                "CONSUMER_CASH_LOAN_V1",
                50_000_000L,
                24,
                "Chi tiêu cá nhân",
                "ACC-000001",
                List.of(new SubmitLoanApplicationCommand.DocumentReference(
                        "DMS-OBJ-7c090f3c3fea4b58",
                        LoanApplicationDocumentType.INCOME_PROOF
                ))
        );
    }

    private static MockResponse successResponse(
            boolean bodyReplayed,
            String headerReplayed) {
        return new MockResponse()
                .setResponseCode(202)
                .setHeader(
                        "Content-Type",
                        MediaType.APPLICATION_JSON_VALUE
                )
                .setHeader("X-Idempotency-Replayed", headerReplayed)
                .setBody("""
                        {
                          "loanApplicationId": "%s",
                          "applicationStatus": "PENDING_EVALUATION",
                          "submittedAt": "%s",
                          "idempotencyReplayed": %s
                        }
                        """.formatted(
                        APPLICATION_ID,
                        SUBMITTED_AT,
                        bodyReplayed
                ));
    }

    private static MockResponse errorResponse(int status, String code) {
        return new MockResponse()
                .setResponseCode(status)
                .setHeader(
                        "Content-Type",
                        MediaType.APPLICATION_JSON_VALUE
                )
                .setBody("""
                        {
                          "error": {
                            "code": "%s",
                            "message": "Safe Saga message.",
                            "retryable": false,
                            "details": []
                          },
                          "meta": {
                            "correlationId": "%s",
                            "timestamp": "2026-07-29T10:15:31Z"
                          }
                        }
                        """.formatted(code, CORRELATION_ID));
    }
}
