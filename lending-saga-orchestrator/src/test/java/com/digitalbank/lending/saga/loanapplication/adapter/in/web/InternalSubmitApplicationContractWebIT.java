package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.CIF_CODE;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.CORRELATION_ID;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.CUSTOMER_SUBJECT;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.IDEMPOTENCY_KEY;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.REQUEST_HASH;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.authorizedRequest;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.logicalKey;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.validBody;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.saga.AbstractSagaWebIT;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordData;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.idempotency.api.NewIdempotencyRecord;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
import com.digitalbank.lending.saga.platform.security.TestJwtDecoderConfiguration;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;

/**
 * Protects the internal submit response and durable idempotency contract.
 *
 * <p>Requests pass through the real MVC and application layers into
 * PostgreSQL. The tests verify accepted responses, stable replay, retryable
 * processing conflicts, and immutable state after a payload conflict.</p>
 */
@Import(TestJwtDecoderConfiguration.class)
class InternalSubmitApplicationContractWebIT extends AbstractSagaWebIT {

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Autowired
    private IdempotencyRecordStore idempotencyRecordStore;

    /**
     * Verifies the accepted envelope, trusted ownership, and safe response data.
     */
    @Test
    void submit_ShouldReturnAcceptedAndPersistTrustedOwnership_WhenBffTokenIsValid()
            throws Exception {
        var result = mockMvc.perform(authorizedRequest(validBody(), IDEMPOTENCY_KEY))
                .andExpect(status().isAccepted())
                .andExpect(header().string(CorrelationContext.HEADER_NAME, CORRELATION_ID))
                .andExpect(header().string(
                        InternalSubmitApplicationController.IDEMPOTENCY_REPLAYED_HEADER,
                        "false"))
                .andExpect(jsonPath("$.applicationStatus").value("PENDING_EVALUATION"))
                .andExpect(jsonPath("$.idempotencyReplayed").value(false))
                .andReturn();

        String responseBody = result.getResponse().getContentAsString();
        assertThat(responseBody).doesNotContain(
                CUSTOMER_SUBJECT,
                CIF_CODE,
                "requestHash",
                "responseSnapshot",
                "\"version\"");

        JsonNode response = objectMapper.readTree(responseBody);
        UUID applicationId = UUID.fromString(response.path("loanApplicationId").asText());
        LoanApplicationData stored = loanApplicationStore.findById(applicationId).orElseThrow();

        assertThat(stored.customerSubject()).isEqualTo(CUSTOMER_SUBJECT);
        assertThat(stored.cifCode()).isEqualTo(CIF_CODE);
        assertThat(stored.documents()).hasSize(1);
        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
    }

    /**
     * Verifies that an exact retry returns the original result without duplicates.
     */
    @Test
    void submit_ShouldReturnStableReplay_WhenKeyAndPayloadAreRepeated() throws Exception {
        String original = mockMvc.perform(authorizedRequest(validBody(), IDEMPOTENCY_KEY))
                .andExpect(status().isAccepted())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String replay = mockMvc.perform(authorizedRequest(validBody(), IDEMPOTENCY_KEY))
                .andExpect(status().isAccepted())
                .andExpect(header().string(
                        InternalSubmitApplicationController.IDEMPOTENCY_REPLAYED_HEADER,
                        "true"))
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

    /**
     * Verifies the retry instruction while an identical request is processing.
     */
    @Test
    void submit_ShouldReturnRetryAfter_WhenSameRequestIsProcessing() throws Exception {
        idempotencyRecordStore.insertProcessing(
                new NewIdempotencyRecord(
                        logicalKey(),
                        REQUEST_HASH,
                        1,
                        Instant.parse("2026-07-26T00:00:00Z"),
                        null));

        mockMvc.perform(authorizedRequest(validBody(), IDEMPOTENCY_KEY))
                .andExpect(status().isConflict())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "2"))
                .andExpect(jsonPath("$.error.code")
                        .value("IDEMPOTENCY_REQUEST_IN_PROGRESS"))
                .andExpect(jsonPath("$.error.retryable").value(true));

        assertThat(loanApplicationStore.count()).isZero();
        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
    }

    /**
     * Verifies that a conflicting payload cannot mutate the accepted
     * application or its durable idempotency evidence.
     */
    @Test
    void submit_ShouldKeepOriginalState_WhenKeyIsReusedWithDifferentData()
            throws Exception {
        mockMvc.perform(authorizedRequest(validBody(), IDEMPOTENCY_KEY))
                .andExpect(status().isAccepted());

        IdempotencyRecordData recordBefore =
                idempotencyRecordStore.find(logicalKey()).orElseThrow();
        LoanApplicationData applicationBefore =
                loanApplicationStore.findById(recordBefore.resourceId()).orElseThrow();
        long documentsBefore = documentReferenceCount();

        String changedBody = validBody().replace("50000000", "60000000");
        mockMvc.perform(authorizedRequest(changedBody, IDEMPOTENCY_KEY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code")
                        .value("IDEMPOTENCY_PAYLOAD_CONFLICT"))
                .andExpect(jsonPath("$.error.retryable").value(false));

        IdempotencyRecordData recordAfter =
                idempotencyRecordStore.find(logicalKey()).orElseThrow();
        LoanApplicationData applicationAfter =
                loanApplicationStore.findById(recordBefore.resourceId()).orElseThrow();

        assertThat(recordAfter).isEqualTo(recordBefore);
        assertThat(applicationAfter).isEqualTo(applicationBefore);
        assertThat(documentReferenceCount()).isEqualTo(documentsBefore);
        assertThat(loanApplicationStore.count()).isEqualTo(1);
        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
    }

    private long documentReferenceCount() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM loan_document_reference",
                Long.class);
        return count == null ? 0L : count;
    }
}
