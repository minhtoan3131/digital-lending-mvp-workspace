package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request
        .SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.saga.AbstractSagaWebIT;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyOperationType;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.idempotency.api.NewIdempotencyRecord;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
import com.digitalbank.lending.saga.platform.security.TestJwtDecoderConfiguration;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Verifies the internal loan application submission API across the HTTP,
 * security, application, idempotency, and PostgreSQL persistence layers.
 *
 * <p>The tests protect the following API rules:</p>
 *
 * <ul>
 *   <li>only an authorized BFF service token may submit an application;</li>
 *   <li>trusted customer headers are stored as application ownership data;</li>
 *   <li>unknown fields, invalid values, and scalar coercion are rejected
 *       before any durable state is created;</li>
 *   <li>repeating the same idempotency key and payload returns the original
 *       application result without creating duplicate records;</li>
 *   <li>reusing an idempotency key with a different payload returns a
 *       conflict response;</li>
 *   <li>a request that is already being processed returns a retryable
 *       conflict response with the {@code Retry-After} header;</li>
 *   <li>responses do not expose trusted customer data or internal
 *       idempotency data.</li>
 * </ul>
 *
 * <p>These are integration tests. Requests pass through the real Spring MVC
 * and Spring Security filter chains, while application and idempotency state
 * is stored in the test PostgreSQL database.</p>
 */
@Import(TestJwtDecoderConfiguration.class)
class InternalSubmitApplicationWebIT extends AbstractSagaWebIT {

    private static final String PATH = "/internal/v1/loan-applications";
    private static final String CORRELATION_ID =
            "11111111-1111-4111-8111-111111111111";
    private static final String IDEMPOTENCY_KEY =
            "22222222-2222-4222-8222-222222222222";
    private static final String CUSTOMER_SUBJECT = "customer-user-001";
    private static final String CIF_CODE = "CIF000001";
    private static final String REQUEST_HASH =
            "dd7e85c3537d64165da8462e7736e2c1"
                    + "118599a92ae602645332ba8b66a3fa5d";
    private static final String VALID_BODY =
            """
            {
              "productCode": "CONSUMER_CASH_LOAN_V1",
              "requestedAmount": 50000000,
              "termMonths": 24,
              "loanPurpose": "Chi tiêu cá nhân",
              "settlementAccountId": "ACC-000001",
              "documents": [
                {
                  "documentId": "DMS-OBJ-7c090f3c3fea4b58",
                  "documentType": "INCOME_PROOF"
                }
              ]
            }
            """;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Autowired
    private IdempotencyRecordStore idempotencyRecordStore;

    @Test
    void submit_ShouldReturnAcceptedAndPersistTrustedOwnership_WhenBffTokenIsValid()
            throws Exception {
        var result = mockMvc.perform(
                        request(VALID_BODY, IDEMPOTENCY_KEY)
                                .with(jwt().jwt(
                                        InternalSubmitApplicationWebIT::bffServiceJwt
                                ))
                )
                .andExpect(status().isAccepted())
                .andExpect(header().string(
                        CorrelationContext.HEADER_NAME,
                        CORRELATION_ID
                ))
                .andExpect(header().string(
                        InternalSubmitApplicationController
                                .IDEMPOTENCY_REPLAYED_HEADER,
                        "false"
                ))
                .andExpect(jsonPath("$.applicationStatus")
                        .value("PENDING_EVALUATION"))
                .andExpect(jsonPath("$.idempotencyReplayed").value(false))
                .andReturn();

        String responseBody = result.getResponse().getContentAsString();
        assertThat(responseBody).doesNotContain(
                CUSTOMER_SUBJECT,
                CIF_CODE,
                "requestHash",
                "responseSnapshot",
                "\"version\""
        );

        JsonNode response = objectMapper.readTree(responseBody);
        UUID applicationId = UUID.fromString(
                response.path("loanApplicationId").asText()
        );
        LoanApplicationData stored = loanApplicationStore.findById(applicationId)
                .orElseThrow();

        assertThat(stored.customerSubject()).isEqualTo(CUSTOMER_SUBJECT);
        assertThat(stored.cifCode()).isEqualTo(CIF_CODE);
        assertThat(stored.documents()).hasSize(1);
        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
    }

    @Test
    void submit_ShouldReturnStableReplay_WhenKeyAndPayloadAreRepeated()
            throws Exception {
        String original = mockMvc.perform(
                        authorizedRequest(VALID_BODY, IDEMPOTENCY_KEY)
                )
                .andExpect(status().isAccepted())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String replay = mockMvc.perform(
                        authorizedRequest(VALID_BODY, IDEMPOTENCY_KEY)
                )
                .andExpect(status().isAccepted())
                .andExpect(header().string(
                        InternalSubmitApplicationController
                                .IDEMPOTENCY_REPLAYED_HEADER,
                        "true"
                ))
                .andExpect(jsonPath("$.idempotencyReplayed").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode originalJson = objectMapper.readTree(original);
        JsonNode replayJson = objectMapper.readTree(replay);
        assertThat(replayJson.path("loanApplicationId"))
                .isEqualTo(originalJson.path("loanApplicationId"));
        assertThat(replayJson.path("applicationStatus"))
                .isEqualTo(originalJson.path("applicationStatus"));
        assertThat(replayJson.path("submittedAt"))
                .isEqualTo(originalJson.path("submittedAt"));
        assertThat(loanApplicationStore.count()).isEqualTo(1);
        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
    }

    @Test
    void submit_ShouldReturnPayloadConflict_WhenKeyIsReusedWithDifferentData()
            throws Exception {
        mockMvc.perform(authorizedRequest(VALID_BODY, IDEMPOTENCY_KEY))
                .andExpect(status().isAccepted());

        String changedBody = VALID_BODY.replace("50000000", "60000000");
        mockMvc.perform(authorizedRequest(changedBody, IDEMPOTENCY_KEY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code")
                        .value("IDEMPOTENCY_PAYLOAD_CONFLICT"))
                .andExpect(jsonPath("$.error.retryable").value(false));

        assertThat(loanApplicationStore.count()).isEqualTo(1);
        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
    }

    @Test
    void submit_ShouldReturnRetryAfter_WhenSameRequestIsProcessing()
            throws Exception {
        idempotencyRecordStore.insertProcessing(
                new NewIdempotencyRecord(
                        logicalKey(),
                        REQUEST_HASH,
                        1,
                        Instant.parse("2026-07-26T00:00:00Z"),
                        null
                )
        );

        mockMvc.perform(authorizedRequest(VALID_BODY, IDEMPOTENCY_KEY))
                .andExpect(status().isConflict())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "2"))
                .andExpect(jsonPath("$.error.code")
                        .value("IDEMPOTENCY_REQUEST_IN_PROGRESS"))
                .andExpect(jsonPath("$.error.retryable").value(true));

        assertThat(loanApplicationStore.count()).isZero();
        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
    }

    @Test
    void submit_ShouldRejectUnknownFieldsBeforeDurableAdmission()
            throws Exception {
        String unknownRootField = VALID_BODY.replace(
                "\"productCode\"",
                "\"customerSubject\":\"fake\",\"productCode\""
        );
        String unknownNestedField = VALID_BODY.replace(
                "\"documentType\": \"INCOME_PROOF\"",
                "\"owner\":\"fake\",\"documentType\":\"INCOME_PROOF\""
        );

        for (String body : List.of(unknownRootField, unknownNestedField)) {
            mockMvc.perform(authorizedRequest(body, IDEMPOTENCY_KEY))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code")
                            .value("REQUEST_UNKNOWN_FIELD"));
        }

        assertThat(loanApplicationStore.count()).isZero();
        assertThat(idempotencyRecordStore.count()).isZero();
    }

    @Test
    void submit_ShouldRejectNumericCoercionBeforeDurableAdmission()
            throws Exception {
        String stringAmount = VALID_BODY.replace(
                "50000000",
                "\"50000000\""
        );
        String decimalAmount = VALID_BODY.replace(
                "50000000",
                "50000000.5"
        );

        for (String body : List.of(stringAmount, decimalAmount)) {
            mockMvc.perform(authorizedRequest(body, IDEMPOTENCY_KEY))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code")
                            .value("REQUEST_VALIDATION_FAILED"));
        }

        assertThat(loanApplicationStore.count()).isZero();
        assertThat(idempotencyRecordStore.count()).isZero();
    }

    @Test
    void submit_ShouldReturnRequiredError_WhenIdempotencyHeaderIsMissing()
            throws Exception {
        mockMvc.perform(
                        request(VALID_BODY, null)
                                .with(jwt().jwt(
                                        InternalSubmitApplicationWebIT::bffServiceJwt
                                ))
                )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("IDEMPOTENCY_KEY_REQUIRED"));

        assertThat(idempotencyRecordStore.count()).isZero();
    }

    @Test
    void submit_ShouldReturnInvalidError_WhenIdempotencyKeyIsNotUuidV4()
            throws Exception {
        mockMvc.perform(authorizedRequest(VALID_BODY, "not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("IDEMPOTENCY_KEY_INVALID"));

        assertThat(idempotencyRecordStore.count()).isZero();
    }

    @Test
    void submit_ShouldRejectMissingTrustedCustomerHeaderBeforePersistence()
            throws Exception {
        mockMvc.perform(
                        request(
                                VALID_BODY,
                                IDEMPOTENCY_KEY,
                                null
                        ).with(jwt().jwt(
                                InternalSubmitApplicationWebIT::bffServiceJwt
                        ))
                )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("REQUEST_VALIDATION_FAILED"));

        assertThat(loanApplicationStore.count()).isZero();
        assertThat(idempotencyRecordStore.count()).isZero();
    }

    @Test
    void submit_ShouldReturnUnauthorizedAndCreateNoState_WhenTokenIsMissing()
            throws Exception {
        mockMvc.perform(request(VALID_BODY, IDEMPOTENCY_KEY))
                .andExpect(status().isUnauthorized());

        assertThat(loanApplicationStore.count()).isZero();
        assertThat(idempotencyRecordStore.count()).isZero();
    }

    @Test
    void submit_ShouldReturnForbiddenAndCreateNoState_WhenTokenIsCustomerToken()
            throws Exception {
        mockMvc.perform(
                        request(VALID_BODY, IDEMPOTENCY_KEY)
                                .with(jwt().jwt(
                                        InternalSubmitApplicationWebIT::customerJwt
                                ))
                )
                .andExpect(status().isForbidden());

        assertThat(loanApplicationStore.count()).isZero();
        assertThat(idempotencyRecordStore.count()).isZero();
    }

    private static MockHttpServletRequestBuilder authorizedRequest(
            String body,
            String idempotencyKey) {
        return request(body, idempotencyKey)
                .with(jwt().jwt(InternalSubmitApplicationWebIT::bffServiceJwt));
    }

    private static MockHttpServletRequestBuilder request(
            String body,
            String idempotencyKey) {
        return request(body, idempotencyKey, CUSTOMER_SUBJECT);
    }

    private static MockHttpServletRequestBuilder request(
            String body,
            String idempotencyKey,
            String customerSubject) {
        MockHttpServletRequestBuilder request = post(PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .header(CorrelationContext.HEADER_NAME, CORRELATION_ID)
                .header(
                        InternalSubmitApplicationController.CUSTOMER_CIF_HEADER,
                        CIF_CODE
                )
                .content(body);

        if (customerSubject != null) {
            request.header(
                    InternalSubmitApplicationController.CUSTOMER_SUBJECT_HEADER,
                    customerSubject
            );
        }
        if (idempotencyKey != null) {
            request.header(
                    InternalSubmitApplicationController.IDEMPOTENCY_KEY_HEADER,
                    idempotencyKey
            );
        }
        return request;
    }

    private static LogicalIdempotencyKey logicalKey() {
        return new LogicalIdempotencyKey(
                CUSTOMER_SUBJECT,
                IdempotencyOperationType.SUBMIT_APPLICATION,
                UUID.fromString(IDEMPOTENCY_KEY)
        );
    }

    private static Jwt.Builder bffServiceJwt(Jwt.Builder builder) {
        return builder
                .issuer("http://127.0.0.1:8446/realms/digital-lending-mvp")
                .audience(List.of("lending-saga-orchestrator"))
                .claim("azp", "lending-bff-gateway")
                .claim("scope", "lending.saga.invoke");
    }

    private static Jwt.Builder customerJwt(Jwt.Builder builder) {
        return builder
                .issuer("http://127.0.0.1:8446/realms/digital-lending-mvp")
                .subject(CUSTOMER_SUBJECT)
                .audience(List.of("lending-bff-gateway"))
                .claim("cifCode", CIF_CODE)
                .claim("scope", "lending.application.submit");
    }
}

