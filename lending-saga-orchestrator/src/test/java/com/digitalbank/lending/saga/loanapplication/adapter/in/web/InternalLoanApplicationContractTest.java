package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.saga.audit.api.SecurityAuditPersistenceException;
import com.digitalbank.lending.saga.loanapplication.api.ApplicationStateConflictException;
import com.digitalbank.lending.saga.loanapplication.api.ConcurrentLoanApplicationUpdateException;
import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationUnavailableException;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationQuery;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationResult;
import com.digitalbank.lending.saga.loanapplication.api.GetLoanApplicationUseCase;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationNotFoundException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStatus;
import com.digitalbank.lending.saga.loanapplication.api.OtpVerificationFailedException;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractCommand;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractResult;
import com.digitalbank.lending.saga.loanapplication.api.SignLoanContractUseCase;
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
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Protects read/sign transport mapping, JSON shape, and safe error responses.
 *
 * <p>Security is tested separately with the real Spring filter chain.
 * The mocked use cases make HTTP boundary failures easy to isolate.</p>
 */
class InternalLoanApplicationContractTest {

    private static final UUID APPLICATION_ID =
            UUID.fromString("dc922f8f-e9b8-46e9-99a8-b632058a1c18");
    private static final String CORRELATION_ID = "11111111-1111-4111-8111-111111111111";
    private static final String PATH = "/internal/v1/loan-applications/" + APPLICATION_ID;
    private static final Instant TIME = Instant.parse("2026-08-21T03:00:00Z");
    private static final String BODY = """
            {"contractVersion":"1.0","otpCode":"123456"}
            """;

    private GetLoanApplicationUseCase getUseCase;
    private SignLoanContractUseCase signUseCase;
    private ObjectMapper objectMapper;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        getUseCase = mock(GetLoanApplicationUseCase.class);
        signUseCase = mock(SignLoanContractUseCase.class);
        objectMapper = Jackson2ObjectMapperBuilder.json()
                .featuresToEnable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .featuresToDisable(
                        MapperFeature.ALLOW_COERCION_OF_SCALARS,
                        DeserializationFeature.ACCEPT_FLOAT_AS_INT,
                        SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build();
        var controller = new InternalLoanApplicationController(
                getUseCase, signUseCase, new InternalLoanApplicationRequestMapper());
        var factory = new SagaApiErrorResponseFactory(Clock.fixed(TIME, ZoneOffset.UTC));
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new InternalLoanApplicationExceptionHandler(factory))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .addFilters(new CorrelationIdFilter(new CorrelationIdResolver()))
                .build();
    }

    /**
     * Protects request input values from accidental exposure when the request
     * is formatted for a log or diagnostic message.
     */
    @Test
    void toString_ShouldHideInputValues_WhenRequestIsFormatted() {
        String contractVersion = "1.0";
        String otpCode = "123456";
        var request = new InternalContractSignatureRequest(contractVersion, otpCode);

        String text = request.toString();
        boolean exposesInput = text.contains(contractVersion) || text.contains(otpCode);

        // Check a boolean so a failed assertion does not print the request or OTP.
        assertThat(exposesInput).as("Request input values must stay hidden").isFalse();
    }

    /** Verifies the exact read field allowlist and trusted query mapping. */
    @Test
    void get_ShouldReturnAllowlistedJson_WhenInputIsValid() throws Exception {
        given(getUseCase.get(any())).willReturn(new GetLoanApplicationResult(
                APPLICATION_ID, "CONSUMER_CASH_LOAN_V1", 50_000_000L, 50_000_000L,
                "VND", 24, "Personal expenses", LoanApplicationStatus.APPROVED,
                false, TIME, TIME, null));

        var response = mockMvc.perform(trusted(get(PATH)))
                .andExpect(status().isOk()).andReturn().getResponse();
        JsonNode json = objectMapper.readTree(response.getContentAsString());
        assertThat(fields(json)).containsExactlyInAnyOrder(
                "loanApplicationId", "productCode", "requestedAmount", "approvedAmount",
                "currency", "termMonths", "loanPurpose", "applicationStatus",
                "contractSigned", "submittedAt", "updatedAt", "disbursementTransactionId");
        assertThat(json.get("loanApplicationId").asText()).isEqualTo(APPLICATION_ID.toString());
        assertThat(json.get("approvedAmount").asLong()).isEqualTo(50_000_000L);
        assertThat(json.get("disbursementTransactionId").isNull()).isTrue();
        assertThat(Instant.parse(json.get("submittedAt").asText())).isEqualTo(TIME);
        assertThat(Instant.parse(json.get("updatedAt").asText())).isEqualTo(TIME);
        assertThat(response.getHeader(CorrelationContext.HEADER_NAME)).isEqualTo(CORRELATION_ID);

        var captor = ArgumentCaptor.forClass(GetLoanApplicationQuery.class);
        then(getUseCase).should().get(captor.capture());
        assertThat(captor.getValue()).isEqualTo(new GetLoanApplicationQuery(
                APPLICATION_ID, "customer-user-001", "CIF000001", UUID.fromString(CORRELATION_ID)));
    }

    /** Verifies that null approvedAmount remains an explicit JSON field. */
    @Test
    void get_ShouldKeepNullAmount_WhenApplicationIsPending() throws Exception {
        given(getUseCase.get(any())).willReturn(new GetLoanApplicationResult(
                APPLICATION_ID, "CONSUMER_CASH_LOAN_V1", 50_000_000L, null,
                "VND", 24, "Personal expenses", LoanApplicationStatus.PENDING_EVALUATION,
                false, TIME, TIME, null));
        var response = mockMvc.perform(trusted(get(PATH)))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(objectMapper.readTree(response.getContentAsString())
                .get("approvedAmount").isNull()).isTrue();
    }

    /** Verifies persisted signing data and exact version text at the use-case boundary. */
    @Test
    void sign_ShouldReturnPersistedResult_WhenInputIsValid() throws Exception {
        given(signUseCase.sign(any())).willReturn(
                new SignLoanContractResult(APPLICATION_ID, "01.00", true, TIME));
        var response = mockMvc.perform(trusted(post(PATH + "/contract-signatures"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY.replace("1.0", "01.00")))
                .andExpect(status().isOk()).andReturn().getResponse();
        JsonNode json = objectMapper.readTree(response.getContentAsString());
        assertThat(fields(json)).containsExactlyInAnyOrder(
                "loanApplicationId", "contractVersion", "contractSigned", "contractSignedAt");
        assertThat(json.get("contractVersion").asText()).isEqualTo("01.00");
        var mapped = objectMapper.readValue(
                response.getContentAsString(), InternalContractSignatureResponse.class);
        assertThat(mapped.contractSignedAt()).isEqualTo(TIME);
        assertThat(mapped.contractSigned()).isTrue();
        assertThat(response.getHeader(CorrelationContext.HEADER_NAME)).isEqualTo(CORRELATION_ID);

        var captor = ArgumentCaptor.forClass(SignLoanContractCommand.class);
        then(signUseCase).should().sign(captor.capture());
        assertThat(captor.getValue().contractVersion()).isEqualTo("01.00");
        assertThat(captor.getValue().customerSubject()).isEqualTo("customer-user-001");
        assertThat(captor.getValue().cifCode()).isEqualTo("CIF000001");
        assertThat(captor.getValue().loanApplicationId()).isEqualTo(APPLICATION_ID);
        assertThat(captor.getValue().correlationId()).isEqualTo(UUID.fromString(CORRELATION_ID));
        assertThat(captor.getValue().otpCode()).isEqualTo("123456");
    }

    /** Rejects wrong JSON types, missing values, and backend-owned fields before the use case. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidBodies")
    void sign_ShouldRejectBodyBeforeUseCase_WhenJsonIsInvalid(
            String caseName, String body, String code) throws Exception {
        var response = mockMvc.perform(trusted(post(PATH + "/contract-signatures"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andReturn().getResponse();
        assertError(response, code, false);
        then(signUseCase).shouldHaveNoInteractions();
    }

    /** Protects the raw path/header boundary, including correlation replaced by the filter. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidContexts")
    void request_ShouldRejectContextBeforeUseCase_WhenInputIsInvalid(
            String caseName, String applicationId, String subject, String cif, String correlation)
            throws Exception {
        String path = "/internal/v1/loan-applications/" + applicationId;
        var requests = List.of(
                get(path),
                post(path + "/contract-signatures")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY));
        for (var request : requests) {
            if (subject != null) {
                request.header("X-Customer-Subject", subject);
            }
            if (cif != null) {
                request.header("X-Customer-Cif-Code", cif);
            }
            if (correlation != null) {
                request.header(CorrelationContext.HEADER_NAME, correlation);
            }
            var response = mockMvc.perform(request)
                    .andExpect(status().isBadRequest()).andReturn().getResponse();
            assertError(response, "REQUEST_VALIDATION_FAILED", false);
        }
        then(getUseCase).shouldHaveNoInteractions();
        then(signUseCase).shouldHaveNoInteractions();
    }

    /** Checks every submit failure classification without exposing exception details. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("signFailures")
    void sign_ShouldMapSafeError_WhenUseCaseRejects(
            String caseName,
            RuntimeException failure,
            int httpStatus,
            String code,
            boolean retryable) throws Exception {
        given(signUseCase.sign(any())).willThrow(failure);
        var response = mockMvc.perform(trusted(post(PATH + "/contract-signatures"))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().is(httpStatus)).andReturn().getResponse();
        assertError(response, code, retryable);
        assertThat(response.getContentAsString()).doesNotContain(
                "123456", "CIF000001", "customer-user-001", "private SQL details");
    }

    @Test
    void get_ShouldReturnNotFound_WhenUseCaseFindsNoOwnedApplication() throws Exception {
        given(getUseCase.get(any())).willThrow(new LoanApplicationNotFoundException());
        var response = mockMvc.perform(trusted(get(PATH)))
                .andExpect(status().isNotFound()).andReturn().getResponse();
        assertError(response, "RESOURCE_NOT_FOUND", false);
    }

    @Test
    void sign_ShouldRejectNonJson_WhenContentTypeIsWrong() throws Exception {
        var response = mockMvc.perform(trusted(post(PATH + "/contract-signatures"))
                        .contentType(MediaType.TEXT_PLAIN).content(BODY))
                .andExpect(status().isUnsupportedMediaType()).andReturn().getResponse();
        assertError(response, "REQUEST_VALIDATION_FAILED", false);
        then(signUseCase).shouldHaveNoInteractions();
    }

    private void assertError(MockHttpServletResponse response, String code, boolean retryable)
            throws Exception {
        ApiErrorResponse error = objectMapper.readValue(
                response.getContentAsString(), ApiErrorResponse.class);
        assertThat(error.error().code()).isEqualTo(code);
        assertThat(error.error().retryable()).isEqualTo(retryable);
        assertThat(error.error().details()).isEmpty();
        assertThat(error.meta().timestamp()).isEqualTo(TIME);
        assertThat(error.meta().correlationId())
                .isEqualTo(response.getHeader(CorrelationContext.HEADER_NAME));
        UUID uuid = UUID.fromString(error.meta().correlationId());
        assertThat(uuid.version()).isEqualTo(4);
        assertThat(uuid.toString()).isEqualTo(error.meta().correlationId());
    }

    private static MockHttpServletRequestBuilder trusted(MockHttpServletRequestBuilder request) {
        return request.header("X-Customer-Subject", "customer-user-001")
                .header("X-Customer-Cif-Code", "CIF000001")
                .header(CorrelationContext.HEADER_NAME, CORRELATION_ID);
    }

    private static List<String> fields(JsonNode json) {
        List<String> result = new ArrayList<>();
        json.fieldNames().forEachRemaining(result::add);
        return result;
    }

    private static Stream<Arguments> invalidBodies() {
        return Stream.of(
                Arguments.of("missing body", "", "REQUEST_VALIDATION_FAILED"),
                Arguments.of("null body", "null", "REQUEST_VALIDATION_FAILED"),
                Arguments.of("array body", "[]", "REQUEST_VALIDATION_FAILED"),
                Arguments.of("malformed JSON", "{", "REQUEST_VALIDATION_FAILED"),
                Arguments.of("missing fields", "{}", "REQUEST_VALIDATION_FAILED"),
                Arguments.of("numeric OTP", BODY.replace("\"123456\"", "123456"),
                        "REQUEST_VALIDATION_FAILED"),
                Arguments.of("boolean OTP", BODY.replace("\"123456\"", "true"),
                        "REQUEST_VALIDATION_FAILED"),
                Arguments.of("null OTP", BODY.replace("\"123456\"", "null"),
                        "REQUEST_VALIDATION_FAILED"),
                Arguments.of("short OTP", BODY.replace("123456", "12345"),
                        "REQUEST_VALIDATION_FAILED"),
                Arguments.of("long OTP", BODY.replace("123456", "1234567"),
                        "REQUEST_VALIDATION_FAILED"),
                Arguments.of("OTP whitespace", BODY.replace("123456", " 123456 "),
                        "REQUEST_VALIDATION_FAILED"),
                Arguments.of("numeric version", BODY.replace("\"1.0\"", "1.0"),
                        "REQUEST_VALIDATION_FAILED"),
                Arguments.of("version whitespace", BODY.replace("1.0", " 1.0 "),
                        "REQUEST_VALIDATION_FAILED"),
                Arguments.of("invalid version", BODY.replace("1.0", "v1.0"),
                        "REQUEST_VALIDATION_FAILED"),
                Arguments.of("version over limit", BODY.replace("1.0", "1".repeat(15) + ".0"),
                        "REQUEST_VALIDATION_FAILED"),
                Arguments.of("unknown field", BODY.replace("{", "{\"extra\":true,"),
                        "REQUEST_UNKNOWN_FIELD"),
                Arguments.of("body customer identity", BODY.replace(
                        "{", "{\"customerSubject\":\"attacker\","), "REQUEST_UNKNOWN_FIELD"));
    }

    private static Stream<Arguments> invalidContexts() {
        String applicationId = APPLICATION_ID.toString();
        return Stream.of(
                Arguments.of("bad path", "invalid", "customer-user-001", "CIF000001",
                        CORRELATION_ID),
                Arguments.of("uppercase UUID", applicationId.toUpperCase(), "customer-user-001",
                        "CIF000001", CORRELATION_ID),
                Arguments.of("wrong UUID version", "11111111-1111-1111-8111-111111111111",
                        "customer-user-001", "CIF000001", CORRELATION_ID),
                Arguments.of("missing subject", applicationId, null, "CIF000001", CORRELATION_ID),
                Arguments.of("blank subject", applicationId, " ", "CIF000001", CORRELATION_ID),
                Arguments.of("untrimmed subject", applicationId, " customer-user-001 ",
                        "CIF000001", CORRELATION_ID),
                Arguments.of("long subject", applicationId, "S".repeat(129), "CIF000001",
                        CORRELATION_ID),
                Arguments.of("missing CIF", applicationId, "customer-user-001", null,
                        CORRELATION_ID),
                Arguments.of("invalid CIF", applicationId, "customer-user-001", "cif000001",
                        CORRELATION_ID),
                Arguments.of("missing correlation", applicationId, "customer-user-001",
                        "CIF000001", null),
                Arguments.of("bad correlation", applicationId, "customer-user-001",
                        "CIF000001", "invalid"));
    }

    private static Stream<Arguments> signFailures() {
        return Stream.of(
                Arguments.of("not found", new LoanApplicationNotFoundException(),
                        404, "RESOURCE_NOT_FOUND", false),
                Arguments.of("state conflict", new ApplicationStateConflictException(),
                        409, "APPLICATION_STATE_CONFLICT", false),
                Arguments.of("concurrent update", new ConcurrentLoanApplicationUpdateException(),
                        409, "CONCURRENT_UPDATE_CONFLICT", true),
                Arguments.of("OTP rejected", new OtpVerificationFailedException(),
                        422, "OTP_VERIFICATION_FAILED", false),
                Arguments.of("OTP disabled", new ContractOtpVerificationUnavailableException(),
                        503, "SERVICE_TEMPORARILY_UNAVAILABLE", true),
                Arguments.of(
                        "required audit failure",
                        new SecurityAuditPersistenceException(
                                new IllegalStateException(
                                        "private SQL details customer-user-001")),
                        500,
                        "INTERNAL_PROCESSING_ERROR",
                        true),
                Arguments.of("unexpected failure", new IllegalStateException(
                                "private SQL details 123456 customer-user-001"),
                        500, "INTERNAL_PROCESSING_ERROR", true));

    }
}
