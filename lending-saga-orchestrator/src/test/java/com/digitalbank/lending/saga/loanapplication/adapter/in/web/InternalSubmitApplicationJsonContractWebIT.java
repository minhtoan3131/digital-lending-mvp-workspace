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
        .InternalSubmitApplicationWebTestFixtures.validBody;
import static com.digitalbank.lending.saga.loanapplication.adapter.in.web
        .InternalSubmitApplicationWebTestFixtures.validProductField;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.saga.AbstractSagaWebIT;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.platform.security.TestJwtDecoderConfiguration;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

/**
 * Protects the strict internal JSON schema and backend-owned fields.
 *
 * <p>Invalid JSON shapes and unknown fields must be rejected before any
 * application, idempotency, or document state reaches PostgreSQL.</p>
 */
@Import(TestJwtDecoderConfiguration.class)
class InternalSubmitApplicationJsonContractWebIT extends AbstractSagaWebIT {

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Autowired
    private IdempotencyRecordStore idempotencyRecordStore;

    /**
     * Verifies that scalar coercion and invalid nested values are rejected.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidJsonShapeCases")
    void submit_ShouldRejectInvalidJsonShapeBeforePersistence(
            String caseName,
            String requestBody) throws Exception {
        mockMvc.perform(authorizedRequest(requestBody, IDEMPOTENCY_KEY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("REQUEST_VALIDATION_FAILED"));

        assertNoSubmitState();
    }

    /**
     * Verifies that callers cannot add unsupported or backend-owned fields.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("unknownFieldCases")
    void submit_ShouldRejectUnknownOrBackendFieldBeforePersistence(
            String caseName,
            String requestBody) throws Exception {
        mockMvc.perform(authorizedRequest(requestBody, IDEMPOTENCY_KEY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("REQUEST_UNKNOWN_FIELD"));

        assertNoSubmitState();
    }

    private static Stream<Arguments> invalidJsonShapeCases() {
        return Stream.of(
                Arguments.of(
                        "amount is a string",
                        body(
                                validProductField(),
                                "\"50000000\"",
                                "24",
                                "Purpose",
                                "ACC-000001",
                                documents(1))),
                Arguments.of(
                        "amount is decimal",
                        body(
                                validProductField(),
                                "50000000.5",
                                "24",
                                "Purpose",
                                "ACC-000001",
                                documents(1))),
                Arguments.of(
                        "document type is invalid",
                        body(
                                validProductField(),
                                "50000000",
                                "24",
                                "Purpose",
                                "ACC-000001",
                                """
                                {
                                  "documentId": "DMS-OBJ-01",
                                  "documentType": "PASSPORT_SCAN"
                                }
                                """)),
                Arguments.of(
                        "document element is null",
                        body(
                                validProductField(),
                                "50000000",
                                "24",
                                "Purpose",
                                "ACC-000001",
                                "null")));
    }

    private static Stream<Arguments> unknownFieldCases() {
        return Stream.of(
                Arguments.of(
                        "unknown root field",
                        validBody().replace(
                                "\"productCode\"",
                                "\"unexpected\": true, \"productCode\"")),
                Arguments.of(
                        "unknown nested field",
                        validBody().replace(
                                "\"documentType\"",
                                "\"owner\": \"attacker\", \"documentType\"")),
                Arguments.of(
                        "customer subject must come from trusted header",
                        validBody().replace(
                                "\"productCode\"",
                                "\"customerSubject\": \"attacker\", \"productCode\"")),
                Arguments.of(
                        "status is backend authoritative",
                        validBody().replace(
                                "\"productCode\"",
                                "\"applicationStatus\": \"APPROVED\", \"productCode\"")),
                Arguments.of(
                        "idempotency state is backend authoritative",
                        validBody().replace(
                                "\"productCode\"",
                                "\"requestHash\": \"attacker\", \"productCode\"")));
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
