package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.IDEMPOTENCY_KEY;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.authorizedRequest;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.body;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.document;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.documents;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.validBody;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.validProductField;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.bff.AbstractBffWebIntegrationTest;
import com.digitalbank.lending.bff.loanapplication.application.SagaLoanApplicationSubmissionPort;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.CORRELATION_ID;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import org.junit.jupiter.params.provider.ValueSource;


/**
 * Protects the strict public JSON schema and rejected-input privacy boundary.
 *
 * <p>Malformed types, unknown fields, backend-owned fields, and invalid nested
 * structures must fail before the application port is called.</p>
 */
@ExtendWith(OutputCaptureExtension.class)
class SubmitLoanApplicationJsonContractWebIT extends AbstractBffWebIntegrationTest {

    @MockitoBean
    private SagaLoanApplicationSubmissionPort submissionPort;

    /**
     * Verifies that ambiguous, coerced, trailing, and invalid nested JSON is rejected.
     *
     * <p>These requests must fail before the Saga submission boundary is called.</p>
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidJsonShapeCases")
    void submit_ShouldRejectInvalidJsonShapeWithoutCallingSaga(
            String caseName,
            String requestBody) throws Exception {
        mockMvc.perform(authorizedRequest(requestBody, IDEMPOTENCY_KEY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("REQUEST_VALIDATION_FAILED"));

        then(submissionPort).shouldHaveNoInteractions();
    }

    /**
     * Verifies that clients cannot assign fields owned by backend processing.
     */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "approvedAmount",
            "applicationStatus",
            "contractSigned",
            "customerSubject",
            "cifCode",
            "feeAmount",
            "feeTransactionId",
            "coreTraceNo",
            "operationId",
            "disbursementTransactionId",
            "executionStatus"
    })
    void submit_ShouldRejectBackendOwnedFieldWithoutCallingSaga(String field) throws Exception {
        assertUnknownFieldRejected(addRootField(validBody(), field, "\"untrusted\""));
    }

    /**
     * Verifies that the strict allowlist also applies to generic and nested fields.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("unknownFieldCases")
    void submit_ShouldRejectUnknownFieldWithoutCallingSaga(
            String caseName,
            String requestBody) throws Exception {
        assertUnknownFieldRejected(requestBody);
    }


    /**
     * Verifies that logs expose only stable classification, never rejected input.
     */
    @Test
    void submit_ShouldLogSafeClassificationWithoutRejectedInput(CapturedOutput output)
            throws Exception {
        String privatePurpose = "PRIVATE-PURPOSE-MARKER";
        String privateAccount = "PRIVATE-ACCOUNT-MARKER";
        String privateDocument = "PRIVATE-DOCUMENT-MARKER";
        String unknownFieldName = "PRIVATE-UNKNOWN-FIELD-MARKER";
        String requestBody = addRootField(
                body(
                        validProductField(),
                        "50000000",
                        "24",
                        privatePurpose,
                        privateAccount,
                        document(privateDocument)),
                unknownFieldName,
                "true");

        String response = mockMvc.perform(authorizedRequest(requestBody, IDEMPOTENCY_KEY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("REQUEST_UNKNOWN_FIELD"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(response)
                .doesNotContain(
                        privatePurpose,
                        privateAccount,
                        privateDocument,
                        unknownFieldName);
        assertThat(output.getAll())
                .contains(
                        "operation=SUBMIT_APPLICATION",
                        "code=REQUEST_UNKNOWN_FIELD",
                        "correlationId=" + CORRELATION_ID)
                .doesNotContain(
                        privatePurpose,
                        privateAccount,
                        privateDocument,
                        unknownFieldName,
                        requestBody);
        then(submissionPort).shouldHaveNoInteractions();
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
                                "null")),
                Arguments.of(
                        "known root field is duplicated",
                        validBody().replace(
                                "\"productCode\": \"CONSUMER_CASH_LOAN_V1\"",
                                "\"productCode\": \"CONSUMER_CASH_LOAN_V1\", "
                                        + "\"productCode\": \"CONSUMER_CASH_LOAN_V1\"")),
                Arguments.of(
                        "second root JSON value follows the request",
                        validBody() + " {}")
        );
    }

    private static Stream<Arguments> unknownFieldCases() {
        return Stream.of(
                Arguments.of(
                        "unknown root field",
                        addRootField(validBody(), "unexpected", "true")),
                Arguments.of(
                        "unknown nested field",
                        validBody().replace(
                                "\"documentType\"",
                                "\"owner\": \"attacker\", \"documentType\"")),
                Arguments.of(
                        "application id belongs to backend",
                        addRootField(
                                validBody(),
                                "loanApplicationId",
                                "\"33333333-3333-4333-8333-333333333333\"")),
                Arguments.of(
                        "request hash belongs to backend",
                        addRootField(validBody(), "requestHash", "\"attacker-hash\""))
        );
    }


    /**
     * Asserts the complete public unknown-field contract and the closed Saga boundary.
     */
    private void assertUnknownFieldRejected(String requestBody) throws Exception {
        mockMvc.perform(authorizedRequest(requestBody, IDEMPOTENCY_KEY))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("X-Correlation-ID", CORRELATION_ID))
                .andExpect(jsonPath("$.error.code").value("REQUEST_UNKNOWN_FIELD"))
                .andExpect(jsonPath("$.error.message")
                        .value("The request contains an unsupported field"))
                .andExpect(jsonPath("$.error.retryable").value(false))
                .andExpect(jsonPath("$.error.details").isEmpty())
                .andExpect(jsonPath("$.meta.correlationId").value(CORRELATION_ID))
                .andExpect(jsonPath("$.meta.timestamp").isNotEmpty());

        then(submissionPort).shouldHaveNoInteractions();
    }

    /**
     * Inserts one raw JSON field before the first known root field.
     *
     * <p>The field list and values are controlled by the test. This helper must not
     * be used to build production JSON.</p>
     */
    private static String addRootField(String requestBody, String field, String valueJson) {
        return requestBody.replace(
                "\"productCode\"",
                "\"%s\": %s, \"productCode\"".formatted(field, valueJson));
    }

}
