package com.digitalbank.lending.saga.underwriting.adapter.out.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenUnavailableException;
import com.digitalbank.lending.saga.underwriting.application.port.out.*;
import com.digitalbank.lending.saga.underwriting.domain.AmlAssessment;
import com.digitalbank.lending.saga.underwriting.domain.CreditAssessment;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.digitalbank.lending.saga.underwriting.domain.IdentityAssessment;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.web.client.RestClient;

/**
 * Verifies REST wire contracts, header propagation, and Soft ACL translation
 * for underwriting provider adapters without connecting to a real database.
 *
 * <p>Utilizes {@link MockWebServer} to simulate HTTP endpoints for AML, CIC, and eKYC services.
 */
class SimulatorRestProviderAdaptersTest {

    private MockWebServer server;
    private SimulatorRestWireClient wireClient;

    /**
     * Starts the in-memory mock HTTP server and initializes the test wire client before each test.
     */
    @BeforeEach
    void startServer() throws Exception {
        server = new MockWebServer();
        server.start();
        wireClient = wireClient(Duration.ofSeconds(2));
    }

    /**
     * Shuts down the mock HTTP server after each test execution to release network resources.
     */
    @AfterEach
    void stopServer() throws Exception {
        server.shutdown();
    }

    /**
     * Verifies that when AML screening returns a recognized COMPLETED response with NO_MATERIAL_MATCH,
     * the adapter correctly maps it to {@link AmlAssessment#CLEAR} and transmits required HTTP headers.
     */
    @Test
    void screen_ShouldSendHeadersAndMapClear_WhenAmlResponseIsRecognized() throws Exception {
        server.enqueue(json("""
                {
                  "screeningCaseId":"AML-UW-8bc1ad37-a0b4-46b1-a719-3864d55f406a-AML",
                  "screeningStatus":"COMPLETED",
                  "matchGrade":"NO_MATERIAL_MATCH"
                }
                """));

        AmlAssessment result = new SimulatorAmlScreeningAdapter(wireClient).screen(context());

        assertThat(result).isEqualTo(AmlAssessment.CLEAR);
        RecordedRequest request = server.takeRequest();
        assertThat(request.getPath()).isEqualTo("/simulator/v1/aml/screening-cases");
        assertThat(request.getHeader("Authorization")).isEqualTo("Bearer service-token");
        assertThat(request.getHeader("X-Correlation-ID"))
                .isEqualTo("11111111-1111-4111-8111-111111111111");
        assertThat(request.getBody().readUtf8())
                .contains("\"screeningRequestId\":\"UW-8bc1ad37-a0b4-46b1-a719-3864d55f406a-AML\"")
                .contains("\"customerReference\":\"CIF000001\"");
    }

    /**
     * Verifies that an AML response containing a HARD_HIT match grade is correctly mapped to {@link AmlAssessment#REJECT}.
     */
    @Test
    void screen_ShouldMapReject_WhenAmlReturnsHardHit() {
        server.enqueue(json("""
                {
                  "screeningCaseId":"AML-UW-8bc1ad37-a0b4-46b1-a719-3864d55f406a-AML",
                  "screeningStatus":"COMPLETED",
                  "matchGrade":"HARD_HIT"
                }
                """));

        AmlAssessment result = new SimulatorAmlScreeningAdapter(wireClient).screen(context());

        assertThat(result).isEqualTo(AmlAssessment.REJECT);
    }

    /**
     * Verifies that a read timeout during CIC inquiry is gracefully mapped to
     * {@link CreditAssessment#UNCERTAIN} rather than throwing an unhandled exception.
     */
    @Test
    void load_ShouldMapUncertain_WhenCicTimesOut() {
        server.enqueue(json("""
                {
                  "creditReportId":"late",
                  "reportStatus":"AVAILABLE",
                  "creditAssessment":"ELIGIBLE"
                }
                """).setBodyDelay(300, java.util.concurrent.TimeUnit.MILLISECONDS));
        SimulatorRestWireClient shortClient = wireClient(Duration.ofMillis(100));

        CreditAssessment result =
                new SimulatorCreditAssessmentAdapter(shortClient).load(context());

        assertThat(result).isEqualTo(CreditAssessment.UNCERTAIN);
        assertThat(server.getRequestCount()).isEqualTo(1);
    }

    /**
     * Verifies that an HTTP 403 Forbidden response from a provider throws an operational exception
     * with PROVIDER_AUTHENTICATION_FAILED error code while redacting sensitive details.
     */
    @Test
    void screen_ShouldThrowOperationalFailure_WhenProviderRejectsToken() {
        server.enqueue(new MockResponse().setResponseCode(403).setBody("sensitive-detail"));

        assertThatThrownBy(() -> new SimulatorAmlScreeningAdapter(wireClient).screen(context()))
                .isInstanceOfSatisfying(
                        UnderwritingProviderOperationalException.class,
                        exception -> assertThat(exception.errorCode()).isEqualTo(
                                UnderwritingProviderErrorCode.PROVIDER_AUTHENTICATION_FAILED))
                .hasMessageNotContaining("sensitive-detail");
    }

    /**
     * Verifies that malformed JSON responses from the provider are translated to
     * {@link CreditAssessment#UNCERTAIN} as part of Soft ACL error classification.
     */
    @Test
    void load_ShouldMapUncertain_WhenProviderReturnsMalformedSuccess() {
        server.enqueue(json("{not-json"));

        CreditAssessment result =
                new SimulatorCreditAssessmentAdapter(wireClient).load(context());

        assertThat(result).isEqualTo(CreditAssessment.UNCERTAIN);
    }

    @Test
    void load_ShouldMapAcceptable_WhenCicReturnsEligible() {
        server.enqueue(json("""
            {
              "creditReportId":"CIC-UW-8bc1ad37-a0b4-46b1-a719-3864d55f406a-CIC",
              "reportStatus":"AVAILABLE",
              "creditAssessment":"ELIGIBLE"
            }
            """));

        CreditAssessment result = new SimulatorCreditAssessmentAdapter(wireClient).load(context());

        assertThat(result).isEqualTo(CreditAssessment.ACCEPTABLE);
    }

    @Test
    void verify_ShouldMapVerified_WhenEkycReturnsVerified() {
        server.enqueue(json("""
            {
              "verificationCaseId":"EKYC-UW-8bc1ad37-a0b4-46b1-a719-3864d55f406a-EKYC",
              "verificationStatus":"VERIFIED"
            }
            """));

        IdentityAssessment result = new SimulatorIdentityVerificationAdapter(wireClient).verify(context());

        assertThat(result).isEqualTo(IdentityAssessment.VERIFIED);
    }

    @Test
    void load_ShouldMapUncertain_WhenProviderReturnsHttp500() {
        server.enqueue(new MockResponse().setResponseCode(500).setBody("Internal Server Error"));

        CreditAssessment result = new SimulatorCreditAssessmentAdapter(wireClient).load(context());

        assertThat(result).isEqualTo(CreditAssessment.UNCERTAIN);
    }

    /**
     * Verifies that token acquisition failure halts processing before sending any HTTP request to the provider.
     */
    @Test
    void screen_ShouldNotCallProvider_WhenServiceTokenIsUnavailable() {
        ServiceTokenProvider unavailableTokenProvider = operation -> {
            throw new ServiceTokenUnavailableException("Test token failure");
        };
        SimulatorRestWireClient client = wireClient(
                Duration.ofSeconds(2),
                unavailableTokenProvider);

        assertThatThrownBy(() -> new SimulatorAmlScreeningAdapter(client).screen(context()))
                .isInstanceOfSatisfying(
                        UnderwritingProviderOperationalException.class,
                        exception -> assertThat(exception.errorCode()).isEqualTo(
                                UnderwritingProviderErrorCode.SERVICE_TOKEN_UNAVAILABLE));
        assertThat(server.getRequestCount()).isZero();
    }

    /**
     * Verifies that HTTP 400 Bad Request responses are classified as operational failures
     * rather than provider uncertainties, without exposing raw provider details.
     */
    @Test
    void load_ShouldThrowOperationalFailure_WhenProviderRejectsRequest() {
        server.enqueue(new MockResponse().setResponseCode(400).setBody("raw-provider-detail"));

        assertThatThrownBy(() -> new SimulatorCreditAssessmentAdapter(wireClient).load(context()))
                .isInstanceOfSatisfying(
                        UnderwritingProviderOperationalException.class,
                        exception -> assertThat(exception.errorCode()).isEqualTo(
                                UnderwritingProviderErrorCode.PROVIDER_REQUEST_REJECTED))
                .hasMessageNotContaining("raw-provider-detail");
    }


    /**
     * Verifies that responses containing mismatched credit report references map to canonical uncertainty.
     */
    @Test
    void load_ShouldMapUncertain_WhenResponseReferenceDoesNotMatchRequest() {
        server.enqueue(json("""
                {
                  "creditReportId":"CIC-UW-aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa-CIC",
                  "reportStatus":"AVAILABLE",
                  "creditAssessment":"ELIGIBLE"
                }
                """));

        CreditAssessment result = new SimulatorCreditAssessmentAdapter(wireClient).load(context());

        assertThat(result).isEqualTo(CreditAssessment.UNCERTAIN);
    }


    /**
     * Verifies that unknown provider status values map to canonical uncertainty.
     */
    @Test
    void verify_ShouldMapUncertain_WhenProviderReturnsUnknownStatus() {
        server.enqueue(json("""
                {
                  "verificationCaseId":"EKYC-UW-8bc1ad37-a0b4-46b1-a719-3864d55f406a-EKYC",
                  "verificationStatus":"UNKNOWN_PROVIDER_STATUS"
                }
                """));

        IdentityAssessment result =
                new SimulatorIdentityVerificationAdapter(wireClient).verify(context());

        assertThat(result).isEqualTo(IdentityAssessment.UNCERTAIN);
    }


    /**
     * Verifies that responses containing unknown JSON fields map to canonical uncertainty under strict contract rules.
     */
    @Test
    void load_ShouldMapUncertain_WhenResponseContainsUnknownField() {
        server.enqueue(json("""
                {
                  "creditReportId":"CIC-UW-8bc1ad37-a0b4-46b1-a719-3864d55f406a-CIC",
                  "reportStatus":"AVAILABLE",
                  "creditAssessment":"ELIGIBLE",
                  "unexpectedProviderField":"must-not-be-ignored"
                }
                """));

        CreditAssessment result = new SimulatorCreditAssessmentAdapter(wireClient).load(context());

        assertThat(result).isEqualTo(CreditAssessment.UNCERTAIN);
    }

    /**
     * Verifies that an HTTP 200 response with an unparseable body is mapped to canonical uncertainty.
     *
     * <p>The AML adapter acts as an Anti-Corruption Layer (Soft ACL). When a downstream provider
     * returns successful transport status but corrupt or malformed payload content, the adapter
     * must strictly produce {@link AmlAssessment#UNCERTAIN} rather than guessing a definitive outcome.</p>
     */
    @Test
    void screen_ShouldMapUncertain_WhenProviderReturnsMalformedSuccess() {
        server.enqueue(json("{not-json"));

        AmlAssessment result = new SimulatorAmlScreeningAdapter(wireClient).screen(context());

        assertThat(result).isEqualTo(AmlAssessment.UNCERTAIN);
    }


    /**
     * Verifies that an HTTP 200 response with malformed body fails safe to canonical uncertainty.
     *
     * <p>A successful transport status (HTTP 200) does not constitute a valid identity verification
     * unless the response payload strictly satisfies the provider wire contract and passes JSON deserialization.</p>
     */
    @Test
    void verify_ShouldMapUncertain_WhenProviderReturnsMalformedSuccess() {
        server.enqueue(json("{not-json"));

        IdentityAssessment result =
                new SimulatorIdentityVerificationAdapter(wireClient).verify(context());

        assertThat(result).isEqualTo(IdentityAssessment.UNCERTAIN);
    }







    /**
     * Constructs a test wire client with a default mock token provider.
     *
     * @param readTimeout HTTP read timeout duration for the client
     * @return configured wire client instance
     */
    private SimulatorRestWireClient wireClient(Duration readTimeout) {
        ServiceTokenProvider tokenProvider = operation -> new ServiceToken(
                "service-token",
                "Bearer",
                Instant.parse("2026-08-07T01:00:00Z"));
        return wireClient(readTimeout, tokenProvider);
    }

    /**
     * Constructs a test wire client with a custom token provider and strict JSON deserialization settings.
     *
     * @param readTimeout HTTP read timeout duration for the client
     * @param tokenProvider custom service token provider for testing failure scenarios
     * @return configured wire client instance
     */
    private SimulatorRestWireClient wireClient(
            Duration readTimeout,
            ServiceTokenProvider tokenProvider) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(200))
                .build();
        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);

        MappingJackson2HttpMessageConverter jsonConverter =
                new MappingJackson2HttpMessageConverter(JsonMapper.builder()
                        .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                        .build());

        RestClient client = RestClient.builder()
                .baseUrl(server.url("/").toString())
                .requestFactory(requestFactory)
                .messageConverters(converters -> {
                    converters.removeIf(
                            MappingJackson2HttpMessageConverter.class::isInstance);
                    converters.add(jsonConverter);
                })
                .build();
        return new SimulatorRestWireClient(client, tokenProvider);
    }



    /**
     * Creates a deterministic test context with fixed UUIDs and CIF reference.
     *
     * @return initialized underwriting provider context
     */
    private static UnderwritingProviderContext context() {
        return new UnderwritingProviderContext(
                UUID.fromString("8bc1ad37-a0b4-46b1-a719-3864d55f406a"),
                UUID.fromString("dc922f8f-e9b8-46e9-99a8-b632058a1c18"),
                UUID.fromString("11111111-1111-4111-8111-111111111111"),
                "CIF000001");
    }

    /**
     * Helper method to construct a 200 OK JSON MockResponse with the specified body.
     *
     * @param body JSON response body string
     * @return configured MockResponse instance
     */
    private static MockResponse json(String body) {
        return new MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .setBody(body);
    }
}

