package com.digitalbank.lending.saga.disbursement.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.digitalbank.lending.saga.audit.api.SecurityAuditPersistenceException;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementCommand;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementResult;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.in.DisbursementAcceptance;
import com.digitalbank.lending.saga.disbursement.application.port.in.DisbursementConfirmationInvalidException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyPayloadConflictException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyReplayUnavailableException;
import com.digitalbank.lending.saga.loanapplication.api.ApplicationStateConflictException;
import com.digitalbank.lending.saga.loanapplication.api.ConcurrentLoanApplicationUpdateException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationNotFoundException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
import com.digitalbank.lending.saga.platform.correlation.CorrelationIdFilter;
import com.digitalbank.lending.saga.platform.correlation.CorrelationIdResolver;
import com.digitalbank.lending.saga.platform.error.ApiErrorResponse;
import com.digitalbank.lending.saga.platform.error.SagaApiErrorResponseFactory;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Protects the transport rules of the internal disbursement endpoint: the request shape, the JSON
 * of the 202 answer and the HTTP status and code of every failure.
 *
 * <p>The use case is a mock. Security is tested with the real filter chain in
 * {@code InternalDisbursementWebIT}.</p>
 */
class InternalDisbursementContractTest {

    private static final UUID APPLICATION_ID =
            UUID.fromString("dc922f8f-e9b8-46e9-99a8-b632058a1c18");
    private static final UUID TICKET_ID = UUID.fromString("f35e1437-c52f-4be0-93ce-e91956bd82df");
    private static final String CORRELATION_ID = "11111111-1111-4111-8111-111111111111";
    private static final String IDEMPOTENCY_KEY = "22222222-2222-4222-8222-222222222222";
    private static final String SUBJECT = "customer-user-001";
    private static final String CIF = "CIF000001";
    private static final String VALID_BODY = "{\"approvedAmount\":50000000}";
    private static final Instant ACCEPTED_AT = Instant.parse("2026-11-17T10:40:00Z");
    private static final String SECRET_TEXT = "secret-detail";

    private ConfirmDisbursementUseCase useCase;
    private ObjectMapper objectMapper;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        useCase = mock(ConfirmDisbursementUseCase.class);
        objectMapper = Jackson2ObjectMapperBuilder.json()
                .featuresToEnable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .featuresToDisable(
                        MapperFeature.ALLOW_COERCION_OF_SCALARS,
                        DeserializationFeature.ACCEPT_FLOAT_AS_INT,
                        SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build();
        var controller = new InternalDisbursementController(
                useCase, new InternalConfirmDisbursementRequestMapper());
        var factory = new SagaApiErrorResponseFactory(Clock.fixed(ACCEPTED_AT, ZoneOffset.UTC));
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new InternalDisbursementExceptionHandler(factory))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .addFilters(new CorrelationIdFilter(new CorrelationIdResolver()))
                .build();
    }

    @Test
    void toString_ShouldHideAmount_WhenRequestIsFormatted() {
        var request = new InternalConfirmDisbursementRequest(50_000_000L);

        boolean exposesAmount = request.toString().contains("50000000");

        // Check a boolean so a failed assertion does not print the amount.
        assertThat(exposesAmount).as("The request text must hide the amount").isFalse();
    }

    /**
     * Verifies the exact 202 shape, the trusted command and the single correlation header.
     */
    @Test
    void confirm_ShouldReturnAcceptedEnvelope_WhenInputIsValid() throws Exception {
        given(useCase.confirm(any())).willReturn(result(false));

        MockHttpServletResponse response =
                mockMvc.perform(validRequest()).andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(202);
        JsonNode json = objectMapper.readTree(response.getContentAsString());
        assertThat(fields(json)).containsExactlyInAnyOrder("data", "meta");
        assertThat(fields(json.get("data"))).containsExactlyInAnyOrder(
                "loanApplicationId", "disbursementTransactionId", "applicationStatus",
                "acceptedAt");
        assertThat(fields(json.get("meta")))
                .containsExactlyInAnyOrder("correlationId", "idempotencyReplayed");
        assertThat(json.at("/data/loanApplicationId").asText())
                .isEqualTo(APPLICATION_ID.toString());
        assertThat(json.at("/data/disbursementTransactionId").asText())
                .isEqualTo(TICKET_ID.toString());
        assertThat(json.at("/data/applicationStatus").asText()).isEqualTo("DISBURSING");
        assertThat(Instant.parse(json.at("/data/acceptedAt").asText())).isEqualTo(ACCEPTED_AT);
        assertThat(json.at("/meta/correlationId").asText()).isEqualTo(CORRELATION_ID);
        assertThat(response.getHeaders(CorrelationContext.HEADER_NAME))
                .containsExactly(CORRELATION_ID);

        var captor = ArgumentCaptor.forClass(ConfirmDisbursementCommand.class);
        then(useCase).should().confirm(captor.capture());
        assertThat(captor.getValue()).isEqualTo(new ConfirmDisbursementCommand(
                APPLICATION_ID, SUBJECT, CIF, UUID.fromString(CORRELATION_ID),
                UUID.fromString(IDEMPOTENCY_KEY), 50_000_000L));
    }

    /**
     * L14: the replay header must equal {@code meta.idempotencyReplayed}, and the data stays the
     * same as the first answer.
     */
    @Test
    void confirm_ShouldMatchReplayHeaderWithMeta_WhenResultIsReplayed() throws Exception {
        given(useCase.confirm(any())).willReturn(result(true));

        MockHttpServletResponse response =
                mockMvc.perform(validRequest()).andReturn().getResponse();

        JsonNode json = objectMapper.readTree(response.getContentAsString());
        assertThat(response.getStatus()).isEqualTo(202);
        assertThat(response.getHeader(InternalDisbursementController.IDEMPOTENCY_REPLAYED_HEADER))
                .isEqualTo("true");
        assertThat(json.at("/meta/idempotencyReplayed").asBoolean()).isTrue();
        assertThat(json.at("/data/disbursementTransactionId").asText())
                .isEqualTo(TICKET_ID.toString());
    }

    /**
     * Every row of the "request shape" group in the Saga error table. The use case must not run.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidRequests")
    void confirm_ShouldRejectAndSkipUseCase_WhenRequestIsInvalid(
            String caseName,
            MockHttpServletRequestBuilder request,
            int expectedStatus,
            String expectedCode) throws Exception {
        MockHttpServletResponse response = mockMvc.perform(request).andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(expectedStatus);
        assertThat(errorCode(response)).isEqualTo(expectedCode);
        then(useCase).shouldHaveNoInteractions();
    }

    /**
     * Every business and unexpected failure maps to one status and code. An unexpected failure must
     * never produce an old error code or show its message.
     */
    @ParameterizedTest(name = "{1} {2} when {0}")
    @MethodSource("useCaseFailures")
    void confirm_ShouldMapFailure_WhenUseCaseThrows(
            Throwable failure,
            int expectedStatus,
            String expectedCode) throws Exception {
        given(useCase.confirm(any())).willThrow(failure);

        MockHttpServletResponse response =
                mockMvc.perform(validRequest()).andReturn().getResponse();

        ApiErrorResponse body =
                objectMapper.readValue(response.getContentAsString(), ApiErrorResponse.class);
        assertThat(response.getStatus()).isEqualTo(expectedStatus);
        assertThat(body.error().code()).isEqualTo(expectedCode);
        assertThat(body.error().details()).isEmpty();
        assertThat(body.meta().correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(response.getContentAsString()).doesNotContain(SECRET_TEXT);
    }

    private static Stream<Arguments> invalidRequests() {
        String app = APPLICATION_ID.toString();
        String validationFailed = "REQUEST_VALIDATION_FAILED";
        return Stream.of(
                Arguments.of("customer subject header is missing",
                        request(app, null, CIF, IDEMPOTENCY_KEY, CORRELATION_ID, VALID_BODY),
                        400, validationFailed),
                Arguments.of("customer CIF header is missing",
                        request(app, SUBJECT, null, IDEMPOTENCY_KEY, CORRELATION_ID, VALID_BODY),
                        400, validationFailed),
                Arguments.of("customer CIF has a wrong format",
                        request(app, SUBJECT, "cif-1", IDEMPOTENCY_KEY, CORRELATION_ID, VALID_BODY),
                        400, validationFailed),
                Arguments.of("correlation header is missing",
                        request(app, SUBJECT, CIF, IDEMPOTENCY_KEY, null, VALID_BODY),
                        400, validationFailed),
                Arguments.of("correlation ID is not a UUID",
                        request(app, SUBJECT, CIF, IDEMPOTENCY_KEY, "abc", VALID_BODY),
                        400, validationFailed),
                Arguments.of("idempotency key header is missing",
                        request(app, SUBJECT, CIF, null, CORRELATION_ID, VALID_BODY),
                        400, "IDEMPOTENCY_KEY_REQUIRED"),
                Arguments.of("idempotency key is not a UUID",
                        request(app, SUBJECT, CIF, "abc", CORRELATION_ID, VALID_BODY),
                        400, "IDEMPOTENCY_KEY_INVALID"),
                Arguments.of("idempotency key is a UUID v1",
                        request(app, SUBJECT, CIF, "c232ab00-9414-11ec-b3c8-9f6bdeced846",
                                CORRELATION_ID, VALID_BODY),
                        400, "IDEMPOTENCY_KEY_INVALID"),
                Arguments.of("application ID is not a UUID",
                        request("123", SUBJECT, CIF, IDEMPOTENCY_KEY, CORRELATION_ID, VALID_BODY),
                        400, validationFailed),
                Arguments.of("amount is zero", body(app, "{\"approvedAmount\":0}"),
                        400, validationFailed),
                Arguments.of("amount is negative", body(app, "{\"approvedAmount\":-1}"),
                        400, validationFailed),
                Arguments.of("amount is a decimal", body(app, "{\"approvedAmount\":50000000.0}"),
                        400, validationFailed),
                Arguments.of("amount is a string", body(app, "{\"approvedAmount\":\"50000000\"}"),
                        400, validationFailed),
                Arguments.of("amount is larger than int64",
                        body(app, "{\"approvedAmount\":9223372036854775808}"),
                        400, validationFailed),
                Arguments.of("amount is null", body(app, "{\"approvedAmount\":null}"),
                        400, validationFailed),
                Arguments.of("amount is missing", body(app, "{}"), 400, validationFailed),
                Arguments.of("body is empty", body(app, ""), 400, validationFailed),
                Arguments.of("body is a bare number", body(app, "50000000"),
                        400, validationFailed),
                Arguments.of("body has an unknown field",
                        body(app, "{\"approvedAmount\":50000000,\"currency\":\"VND\"}"),
                        400, "REQUEST_UNKNOWN_FIELD"),
                Arguments.of("content type is not JSON",
                        validRequest().contentType(MediaType.TEXT_PLAIN),
                        415, validationFailed));
    }

    private static Stream<Arguments> useCaseFailures() {
        String internal = "INTERNAL_PROCESSING_ERROR";
        return Stream.of(
                Arguments.of(new LoanApplicationNotFoundException(), 404, "RESOURCE_NOT_FOUND"),
                Arguments.of(new ApplicationStateConflictException(), 409,
                        "APPLICATION_STATE_CONFLICT"),
                Arguments.of(new DisbursementConfirmationInvalidException(), 409,
                        "DISBURSEMENT_CONFIRMATION_INVALID"),
                Arguments.of(new ConcurrentLoanApplicationUpdateException(), 409,
                        "CONCURRENT_UPDATE_CONFLICT"),
                Arguments.of(new IdempotencyPayloadConflictException(), 409,
                        "IDEMPOTENCY_PAYLOAD_CONFLICT"),
                Arguments.of(new IdempotencyReplayUnavailableException(SECRET_TEXT),
                        500, internal),
                Arguments.of(new SecurityAuditPersistenceException(
                        new RuntimeException(SECRET_TEXT)), 500, internal),
                Arguments.of(new IllegalStateException(SECRET_TEXT), 500, internal),
                Arguments.of(new IllegalArgumentException(SECRET_TEXT), 500, internal),
                Arguments.of(new DataAccessResourceFailureException(SECRET_TEXT),
                        500, internal));
    }

    private static MockHttpServletRequestBuilder validRequest() {
        return request(APPLICATION_ID.toString(), SUBJECT, CIF, IDEMPOTENCY_KEY, CORRELATION_ID,
                VALID_BODY);
    }

    private static MockHttpServletRequestBuilder body(String applicationId, String body) {
        return request(applicationId, SUBJECT, CIF, IDEMPOTENCY_KEY, CORRELATION_ID, body);
    }

    /** A null header value means "do not send this header". */
    private static MockHttpServletRequestBuilder request(
            String applicationId,
            String subject,
            String cif,
            String key,
            String correlationId,
            String body) {
        MockHttpServletRequestBuilder builder = post(
                "/internal/v1/loan-applications/" + applicationId + "/disbursements")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        header(builder, InternalDisbursementController.CUSTOMER_SUBJECT_HEADER, subject);
        header(builder, InternalDisbursementController.CUSTOMER_CIF_HEADER, cif);
        header(builder, InternalDisbursementController.IDEMPOTENCY_KEY_HEADER, key);
        header(builder, CorrelationContext.HEADER_NAME, correlationId);
        return builder;
    }

    private static void header(MockHttpServletRequestBuilder builder, String name, String value) {
        if (value != null) {
            builder.header(name, value);
        }
    }

    private static ConfirmDisbursementResult result(boolean replayed) {
        return new ConfirmDisbursementResult(
                new DisbursementAcceptance(
                        APPLICATION_ID, TICKET_ID, LoanApplicationStatus.DISBURSING, ACCEPTED_AT),
                replayed);
    }

    private String errorCode(MockHttpServletResponse response) throws Exception {
        return objectMapper.readTree(response.getContentAsString()).path("error").path("code")
                .asText();
    }

    private static List<String> fields(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
