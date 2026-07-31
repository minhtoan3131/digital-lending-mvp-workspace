package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.IDEMPOTENCY_KEY;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.authorizedRequest;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.body;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.document;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.documents;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.request;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.validBody;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.validProductField;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request
        .SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.saga.AbstractSagaWebIT;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.platform.security.TestJwtDecoderConfiguration;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

/**
 * Protects business validation and canonical PostgreSQL persistence.
 *
 * <p>Invalid business partitions must stop before any application,
 * idempotency, or document row is created. Exact valid boundaries must be
 * accepted and stored in their normalized form.</p>
 */
@Import(TestJwtDecoderConfiguration.class)
class InternalSubmitApplicationValidationWebIT extends AbstractSagaWebIT {

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Autowired
    private IdempotencyRecordStore idempotencyRecordStore;

    @Test
    void submit_ShouldRejectMissingIdempotencyKeyBeforePersistence() throws Exception {
        mockMvc.perform(
                        request(validBody(), null)
                                .with(jwt().jwt(
                                        InternalSubmitApplicationWebTestFixtures::bffServiceJwt)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("IDEMPOTENCY_KEY_REQUIRED"));

        assertNoSubmitState();
    }

    @Test
    void submit_ShouldRejectInvalidIdempotencyKeyBeforePersistence() throws Exception {
        mockMvc.perform(authorizedRequest(validBody(), "not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("IDEMPOTENCY_KEY_INVALID"));

        assertNoSubmitState();
    }

    /**
     * Verifies every invalid business partition at the durable admission boundary.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidBusinessCases")
    void submit_ShouldRejectInvalidBusinessBoundaryBeforePersistence(
            String caseName,
            String requestBody) throws Exception {
        mockMvc.perform(authorizedRequest(requestBody, IDEMPOTENCY_KEY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("REQUEST_VALIDATION_FAILED"));

        assertNoSubmitState();
    }

    /**
     * Verifies exact valid boundaries and normalized values in PostgreSQL.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("acceptedBusinessCases")
    void submit_ShouldPersistExactValidBoundary(
            String caseName,
            String amountJson,
            String termJson,
            int documentCount) throws Exception {
        String requestBody = body(
                validProductField(),
                amountJson,
                termJson,
                "  Chi    tiêu cá nhân  ",
                "  ACC-000001  ",
                documents(documentCount));

        String responseBody = mockMvc.perform(
                        authorizedRequest(requestBody, IDEMPOTENCY_KEY))
                .andExpect(status().isAccepted())
                .andReturn()
                .getResponse()
                .getContentAsString();

        UUID applicationId = UUID.fromString(
                objectMapper.readTree(responseBody)
                        .path("loanApplicationId")
                        .asText());
        LoanApplicationData stored =
                loanApplicationStore.findById(applicationId).orElseThrow();

        assertThat(stored.loanPurpose()).isEqualTo("Chi tiêu cá nhân");
        assertThat(stored.settlementAccountId()).isEqualTo("ACC-000001");
        assertThat(stored.documents()).hasSize(documentCount);
        assertThat(loanApplicationStore.count()).isEqualTo(1);
        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
        assertThat(documentReferenceCount()).isEqualTo(documentCount);
    }

    private static Stream<Arguments> invalidBusinessCases() {
        String purposeOver100 = "a ".repeat(51).strip();
        String accountOver64 = "A".repeat(65);
        String documentIdOver64 = "D".repeat(65);

        return Stream.of(
                invalidCase(
                        "missing product",
                        "",
                        "50000000",
                        "24",
                        "Purpose",
                        "ACC-000001",
                        documents(1)),
                invalidCase(
                        "unsupported product",
                        "\"productCode\": \"UNKNOWN\",",
                        "50000000",
                        "24",
                        "Purpose",
                        "ACC-000001",
                        documents(1)),
                invalidCase(
                        "amount below minimum",
                        validProductField(),
                        "9999999",
                        "24",
                        "Purpose",
                        "ACC-000001",
                        documents(1)),
                invalidCase(
                        "amount above maximum",
                        validProductField(),
                        "100000001",
                        "24",
                        "Purpose",
                        "ACC-000001",
                        documents(1)),
                invalidCase(
                        "term outside allowlist",
                        validProductField(),
                        "50000000",
                        "7",
                        "Purpose",
                        "ACC-000001",
                        documents(1)),
                invalidCase(
                        "purpose blank after normalization",
                        validProductField(),
                        "50000000",
                        "24",
                        "   ",
                        "ACC-000001",
                        documents(1)),
                invalidCase(
                        "purpose over 100 after normalization",
                        validProductField(),
                        "50000000",
                        "24",
                        purposeOver100,
                        "ACC-000001",
                        documents(1)),
                invalidCase(
                        "account blank",
                        validProductField(),
                        "50000000",
                        "24",
                        "Purpose",
                        "   ",
                        documents(1)),
                invalidCase(
                        "account over 64",
                        validProductField(),
                        "50000000",
                        "24",
                        "Purpose",
                        accountOver64,
                        documents(1)),
                invalidCase(
                        "zero documents",
                        validProductField(),
                        "50000000",
                        "24",
                        "Purpose",
                        "ACC-000001",
                        ""),
                invalidCase(
                        "six documents",
                        validProductField(),
                        "50000000",
                        "24",
                        "Purpose",
                        "ACC-000001",
                        documents(6)),
                invalidCase(
                        "blank document id",
                        validProductField(),
                        "50000000",
                        "24",
                        "Purpose",
                        "ACC-000001",
                        document("   ")),
                invalidCase(
                        "oversized document id",
                        validProductField(),
                        "50000000",
                        "24",
                        "Purpose",
                        "ACC-000001",
                        document(documentIdOver64)),
                invalidCase(
                        "duplicate document ids after trimming",
                        validProductField(),
                        "50000000",
                        "24",
                        "Purpose",
                        "ACC-000001",
                        document("DMS-OBJ-01") + "," + document(" DMS-OBJ-01 ")));
    }

    private static Arguments invalidCase(
            String name,
            String productField,
            String amountJson,
            String termJson,
            String purpose,
            String accountId,
            String documentsJson) {
        return Arguments.of(
                name,
                body(
                        productField,
                        amountJson,
                        termJson,
                        purpose,
                        accountId,
                        documentsJson));
    }

    private static Stream<Arguments> acceptedBusinessCases() {
        return Stream.of(
                Arguments.of("minimum amount", "10000000", "24", 1),
                Arguments.of("maximum amount", "100000000", "24", 1),
                Arguments.of("term 6", "50000000", "6", 1),
                Arguments.of("term 12", "50000000", "12", 1),
                Arguments.of("term 18", "50000000", "18", 1),
                Arguments.of("term 24", "50000000", "24", 1),
                Arguments.of("term 36", "50000000", "36", 1),
                Arguments.of("five documents", "50000000", "24", 5));
    }

    /**
     * Verifies that a rejected request creates no durable submit state.
     */
    private void assertNoSubmitState() {
        assertThat(loanApplicationStore.count()).isZero();
        assertThat(idempotencyRecordStore.count()).isZero();
        assertThat(documentReferenceCount()).isZero();
    }

    private long documentReferenceCount() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM loan_document_reference",
                Long.class);
        return count == null ? 0L : count;
    }
}
