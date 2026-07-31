package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import static com.digitalbank.lending.bff.loanapplication.adapter.in.web.SubmitLoanApplicationWebTestFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.bff.AbstractBffWebIntegrationTest;
import com.digitalbank.lending.bff.loanapplication.application.SagaLoanApplicationSubmissionPort;
import com.digitalbank.lending.bff.loanapplication.application.SubmitLoanApplicationCommand;
import com.digitalbank.lending.bff.platform.security.SecurityTestUtils;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Protects public business validation and normalization before Saga invocation.
 *
 * <p>Each invalid partition must return a validation error without calling the
 * outbound port. Exact valid boundaries must still be admitted.</p>
 */
class SubmitLoanApplicationValidationWebIT extends AbstractBffWebIntegrationTest {

    @MockitoBean
    private SagaLoanApplicationSubmissionPort submissionPort;

    @Test
    void submit_ShouldRejectMissingIdempotencyKeyWithoutCallingSaga()
            throws Exception {
        mockMvc.perform(request(validBodyWithWhitespace(), null)
                        .with(SecurityTestUtils.validCustomerJwt(
                                "lending.application.submit")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("IDEMPOTENCY_KEY_REQUIRED"));

        then(submissionPort).shouldHaveNoInteractions();
    }

    @Test
    void submit_ShouldRejectInvalidIdempotencyKeyWithoutCallingSaga()
            throws Exception {
        mockMvc.perform(authorizedRequest(validBodyWithWhitespace(), "not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("IDEMPOTENCY_KEY_INVALID"));

        then(submissionPort).shouldHaveNoInteractions();
    }

    /**
     * Verifies that every invalid business partition is rejected before Saga.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidBusinessCases")
    void submit_ShouldRejectInvalidBusinessBoundaryWithoutCallingSaga(
            String caseName,
            String requestBody) throws Exception {
        mockMvc.perform(authorizedRequest(requestBody, IDEMPOTENCY_KEY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("REQUEST_VALIDATION_FAILED"));

        then(submissionPort).shouldHaveNoInteractions();
    }

    /**
     * Verifies that exact valid boundaries remain accepted.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("acceptedBusinessCases")
    void submit_ShouldAcceptExactValidBoundary(
            String caseName,
            String requestBody) throws Exception {
        given(submissionPort.submit(any())).willReturn(result(false));

        mockMvc.perform(authorizedRequest(requestBody, IDEMPOTENCY_KEY))
                .andExpect(status().isAccepted());

        then(submissionPort).should().submit(any());
    }

    /**
     * Verifies canonical text and document IDs passed to the application boundary.
     */
    @Test
    void submit_ShouldPassNormalizedCommand_WhenCustomerInputHasWhitespace()
            throws Exception {
        given(submissionPort.submit(any())).willReturn(result(false));

        mockMvc.perform(
                        authorizedRequest(validBodyWithWhitespace(), IDEMPOTENCY_KEY))
                .andExpect(status().isAccepted());

        ArgumentCaptor<SubmitLoanApplicationCommand> captor =
                ArgumentCaptor.forClass(SubmitLoanApplicationCommand.class);
        then(submissionPort).should().submit(captor.capture());

        SubmitLoanApplicationCommand command = captor.getValue();
        assertThat(command.idempotencyKey().toString()).isEqualTo(IDEMPOTENCY_KEY);
        assertThat(command.loanPurpose()).isEqualTo("Chi tiêu cá nhân");
        assertThat(command.settlementAccountId()).isEqualTo("ACC-000001");
        assertThat(command.documents().getFirst().documentId())
                .isEqualTo("DMS-OBJ-7c090f3c3fea4b58");
        assertThat(command.requestContext().correlationId())
                .isEqualTo(CORRELATION_ID);
    }

    private static Stream<Arguments> invalidBusinessCases() {
        String normalizedPurposeOver100 = "a ".repeat(51).strip();
        String accountOver64 = "A".repeat(65);
        String documentIdOver64 = "D".repeat(65);

        return Stream.of(
                Arguments.of(
                        "missing product",
                        body(
                                "",
                                "50000000",
                                "24",
                                "Purpose",
                                "ACC-000001",
                                documents(1))),
                Arguments.of(
                        "unsupported product",
                        body(
                                "\"productCode\": \"UNKNOWN\",",
                                "50000000",
                                "24",
                                "Purpose",
                                "ACC-000001",
                                documents(1))),
                Arguments.of(
                        "amount below minimum",
                        body(
                                validProductField(),
                                "9999999",
                                "24",
                                "Purpose",
                                "ACC-000001",
                                documents(1))),
                Arguments.of(
                        "amount above maximum",
                        body(
                                validProductField(),
                                "100000001",
                                "24",
                                "Purpose",
                                "ACC-000001",
                                documents(1))),
                Arguments.of(
                        "term outside allowlist",
                        body(
                                validProductField(),
                                "50000000",
                                "7",
                                "Purpose",
                                "ACC-000001",
                                documents(1))),
                Arguments.of(
                        "purpose blank after normalization",
                        body(
                                validProductField(),
                                "50000000",
                                "24",
                                "   ",
                                "ACC-000001",
                                documents(1))),
                Arguments.of(
                        "purpose over 100 after normalization",
                        body(
                                validProductField(),
                                "50000000",
                                "24",
                                normalizedPurposeOver100,
                                "ACC-000001",
                                documents(1))),
                Arguments.of(
                        "account is blank",
                        body(
                                validProductField(),
                                "50000000",
                                "24",
                                "Purpose",
                                "   ",
                                documents(1))),
                Arguments.of(
                        "account is over 64 characters",
                        body(
                                validProductField(),
                                "50000000",
                                "24",
                                "Purpose",
                                accountOver64,
                                documents(1))),
                Arguments.of(
                        "documents is empty",
                        body(
                                validProductField(),
                                "50000000",
                                "24",
                                "Purpose",
                                "ACC-000001",
                                "")),
                Arguments.of(
                        "documents has six items",
                        body(
                                validProductField(),
                                "50000000",
                                "24",
                                "Purpose",
                                "ACC-000001",
                                documents(6))),
                Arguments.of(
                        "document id is blank",
                        body(
                                validProductField(),
                                "50000000",
                                "24",
                                "Purpose",
                                "ACC-000001",
                                document("   "))),
                Arguments.of(
                        "document id is over 64 characters",
                        body(
                                validProductField(),
                                "50000000",
                                "24",
                                "Purpose",
                                "ACC-000001",
                                document(documentIdOver64))),
                Arguments.of(
                        "document ids are duplicate after trimming",
                        body(
                                validProductField(),
                                "50000000",
                                "24",
                                "Purpose",
                                "ACC-000001",
                                document("DMS-OBJ-01") + ","
                                        + document(" DMS-OBJ-01 ")))
        );
    }

    private static Stream<Arguments> acceptedBusinessCases() {
        return Stream.of(
                acceptedCase("minimum amount", "10000000", "24", 1),
                acceptedCase("maximum amount", "100000000", "24", 1),
                acceptedCase("term 6", "50000000", "6", 1),
                acceptedCase("term 12", "50000000", "12", 1),
                acceptedCase("term 18", "50000000", "18", 1),
                acceptedCase("term 24", "50000000", "24", 1),
                acceptedCase("term 36", "50000000", "36", 1),
                acceptedCase("five documents", "50000000", "24", 5)
        );
    }

    private static Arguments acceptedCase(
            String name,
            String amountJson,
            String termJson,
            int documentCount) {
        return Arguments.of(
                name,
                body(
                        validProductField(),
                        amountJson,
                        termJson,
                        "Purpose",
                        "ACC-000001",
                        documents(documentCount)));
    }
}
