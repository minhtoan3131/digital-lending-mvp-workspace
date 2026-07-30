package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.bff.AbstractBffWebIntegrationTest;
import com.digitalbank.lending.bff.loanapplication.application.SagaLoanApplicationSubmissionPort;
import com.digitalbank.lending.bff.loanapplication.application.SubmitLoanApplicationCommand;
import com.digitalbank.lending.bff.loanapplication.application.SubmitLoanApplicationResult;
import com.digitalbank.lending.bff.loanapplication.application.SubmissionRejectedException;
import com.digitalbank.lending.bff.loanapplication.application.SubmissionUnavailableException;
import com.digitalbank.lending.bff.platform.security.SecurityTestUtils;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Protects the public loan application submission contract.
 *
 * <p>The tests pass through Spring MVC and Spring Security. They verify the
 * exact success envelope, Location and replay headers, identity derived from
 * the verified JWT, strict request rejection, and the rule that invalid or
 * unauthorized requests must not reach Saga.</p>
 */
class SubmitLoanApplicationWebIT extends AbstractBffWebIntegrationTest {

    private static final String PATH = "/api/v1/loan-applications";
    private static final String CORRELATION_ID =
            "11111111-1111-4111-8111-111111111111";
    private static final String IDEMPOTENCY_KEY =
            "22222222-2222-4222-8222-222222222222";
    private static final UUID APPLICATION_ID = UUID.fromString(
            "33333333-3333-4333-8333-333333333333"
    );
    private static final Instant SUBMITTED_AT =
            Instant.parse("2026-07-29T10:15:30Z");
    private static final String VALID_BODY =
            """
                    {
                      "productCode": "CONSUMER_CASH_LOAN_V1",
                      "requestedAmount": 50000000,
                      "termMonths": 24,
                      "loanPurpose": "  Chi    tiêu cá nhân  ",
                      "settlementAccountId": " ACC-000001 ",
                      "documents": [
                        {
                          "documentId": " DMS-OBJ-7c090f3c3fea4b58 ",
                          "documentType": "INCOME_PROOF"
                        }
                      ]
                    }
                    """;

    @MockitoBean
    private SagaLoanApplicationSubmissionPort submissionPort;

    @Test
    void submit_ShouldReturnPublicAcceptedContractAndTrustedCommand_WhenValid()
            throws Exception {
        given(submissionPort.submit(any())).willReturn(result(false));

        mockMvc.perform(authorizedRequest(VALID_BODY, IDEMPOTENCY_KEY))
                .andExpect(status().isAccepted())
                .andExpect(header().string(
                        HttpHeaders.LOCATION,
                        PATH + "/" + APPLICATION_ID
                ))
                .andExpect(header().string(
                        "X-Correlation-ID",
                        CORRELATION_ID
                ))
                .andExpect(header().string(
                        "X-Idempotency-Replayed",
                        "false"
                ))
                .andExpect(jsonPath("$.data.loanApplicationId")
                        .value(APPLICATION_ID.toString()))
                .andExpect(jsonPath("$.data.applicationStatus")
                        .value("PENDING_EVALUATION"))
                .andExpect(jsonPath("$.data.submittedAt")
                        .value(SUBMITTED_AT.toString()))
                .andExpect(jsonPath("$.meta.correlationId")
                        .value(CORRELATION_ID))
                .andExpect(jsonPath("$.meta.idempotencyReplayed")
                        .value(false))
                .andExpect(jsonPath("$.customerSubject").doesNotExist())
                .andExpect(jsonPath("$.requestHash").doesNotExist());

        ArgumentCaptor<SubmitLoanApplicationCommand> captor =
                ArgumentCaptor.forClass(SubmitLoanApplicationCommand.class);
        then(submissionPort).should().submit(captor.capture());

        SubmitLoanApplicationCommand command = captor.getValue();
        assertThat(command.requestContext().customerIdentity().subject())
                .isEqualTo("customer-user-001");
        assertThat(command.requestContext().customerIdentity().cifCode())
                .isEqualTo("CIF000001");
        assertThat(command.requestContext().correlationId())
                .isEqualTo(CORRELATION_ID);
        assertThat(command.idempotencyKey().toString())
                .isEqualTo(IDEMPOTENCY_KEY);
        assertThat(command.loanPurpose()).isEqualTo("Chi tiêu cá nhân");
        assertThat(command.settlementAccountId()).isEqualTo("ACC-000001");
        assertThat(command.documents().getFirst().documentId())
                .isEqualTo("DMS-OBJ-7c090f3c3fea4b58");
    }

    @Test
    void submit_ShouldReturnSameLocationAndReplayMarkers_WhenSagaReplays()
            throws Exception {
        given(submissionPort.submit(any())).willReturn(result(true));

        mockMvc.perform(authorizedRequest(VALID_BODY, IDEMPOTENCY_KEY))
                .andExpect(status().isAccepted())
                .andExpect(header().string(
                        HttpHeaders.LOCATION,
                        PATH + "/" + APPLICATION_ID
                ))
                .andExpect(header().string(
                        "X-Idempotency-Replayed",
                        "true"
                ))
                .andExpect(jsonPath("$.meta.idempotencyReplayed")
                        .value(true))
                .andExpect(jsonPath("$.data.submittedAt")
                        .value(SUBMITTED_AT.toString()));
    }

    @Test
    void submit_ShouldPreserveRetryAfter_WhenRequestIsAlreadyProcessing()
            throws Exception {
        given(submissionPort.submit(any())).willThrow(
                new SubmissionRejectedException(
                        SubmissionRejectedException.Reason
                                .IDEMPOTENCY_REQUEST_IN_PROGRESS,
                        2
                )
        );

        mockMvc.perform(authorizedRequest(VALID_BODY, IDEMPOTENCY_KEY))
                .andExpect(status().isConflict())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "2"))
                .andExpect(jsonPath("$.error.code")
                        .value("IDEMPOTENCY_REQUEST_IN_PROGRESS"))
                .andExpect(jsonPath("$.error.retryable").value(true));
    }

    @Test
    void submit_ShouldReturnConflict_WhenKeyWasUsedWithDifferentData()
            throws Exception {
        given(submissionPort.submit(any())).willThrow(
                new SubmissionRejectedException(
                        SubmissionRejectedException.Reason
                                .IDEMPOTENCY_PAYLOAD_CONFLICT
                )
        );

        mockMvc.perform(authorizedRequest(VALID_BODY, IDEMPOTENCY_KEY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code")
                        .value("IDEMPOTENCY_PAYLOAD_CONFLICT"))
                .andExpect(jsonPath("$.error.retryable").value(false));
    }

    @Test
    void submit_ShouldReturnSafeUnavailable_WhenSagaResultIsUnusable()
            throws Exception {
        given(submissionPort.submit(any())).willThrow(
                new SubmissionUnavailableException()
        );

        mockMvc.perform(authorizedRequest(VALID_BODY, IDEMPOTENCY_KEY))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code")
                        .value("SERVICE_TEMPORARILY_UNAVAILABLE"))
                .andExpect(jsonPath("$.error.retryable").value(true))
                .andExpect(jsonPath("$.error.message")
                        .value("The service is temporarily unavailable"));
    }

    @Test
    void submit_ShouldRejectMissingIdempotencyKeyWithoutCallingSaga()
            throws Exception {
        mockMvc.perform(
                        post(PATH)
                                .header("X-Correlation-ID", CORRELATION_ID)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(VALID_BODY)
                                .with(SecurityTestUtils.validCustomerJwt(
                                        "lending.application.submit"
                                ))
                )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("IDEMPOTENCY_KEY_REQUIRED"));

        then(submissionPort).should(never()).submit(any());
    }

    @Test
    void submit_ShouldRejectInvalidIdempotencyKeyWithoutCallingSaga()
            throws Exception {
        mockMvc.perform(authorizedRequest(VALID_BODY, "not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("IDEMPOTENCY_KEY_INVALID"));

        then(submissionPort).should(never()).submit(any());
    }

    @Test
    void submit_ShouldRejectUnknownAndCoercedFieldsWithoutCallingSaga()
            throws Exception {
        String unknownField = VALID_BODY.replace(
                "\"productCode\":",
                "\"customerSubject\": \"attacker\", \"productCode\":"
        );
        mockMvc.perform(authorizedRequest(unknownField, IDEMPOTENCY_KEY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("REQUEST_UNKNOWN_FIELD"));

        String coercedAmount = VALID_BODY.replace(
                "50000000",
                "\"50000000\""
        );
        mockMvc.perform(authorizedRequest(coercedAmount, IDEMPOTENCY_KEY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("REQUEST_VALIDATION_FAILED"));

        then(submissionPort).should(never()).submit(any());
    }

    @Test
    void submit_ShouldRejectDuplicateNormalizedDocumentIdsWithoutCallingSaga()
            throws Exception {
        String duplicateDocuments =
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
                            },
                            {
                              "documentId": " DMS-OBJ-7c090f3c3fea4b58 ",
                              "documentType": "INCOME_PROOF"
                            }
                          ]
                        }
                        """;

        mockMvc.perform(authorizedRequest(duplicateDocuments, IDEMPOTENCY_KEY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code")
                        .value("REQUEST_VALIDATION_FAILED"));

        then(submissionPort).should(never()).submit(any());
    }

    @Test
    void submit_ShouldReturnUnauthorizedWithoutCallingSaga_WhenTokenIsMissing()
            throws Exception {
        mockMvc.perform(request(VALID_BODY, IDEMPOTENCY_KEY))
                .andExpect(status().isUnauthorized());

        then(submissionPort).should(never()).submit(any());
    }

    @Test
    void submit_ShouldReturnForbiddenWithoutCallingSaga_WhenScopeIsMissing()
            throws Exception {
        mockMvc.perform(
                        request(VALID_BODY, IDEMPOTENCY_KEY)
                                .with(SecurityTestUtils.validCustomerJwt(
                                        "lending.dashboard.read"
                                ))
                )
                .andExpect(status().isForbidden());

        then(submissionPort).should(never()).submit(any());
    }

    private static MockHttpServletRequestBuilder authorizedRequest(
            String body,
            String idempotencyKey) {
        return request(body, idempotencyKey)
                .with(SecurityTestUtils.validCustomerJwt(
                        "lending.application.submit"
                ));
    }

    private static MockHttpServletRequestBuilder request(
            String body,
            String idempotencyKey) {
        return post(PATH)
                .header("X-Correlation-ID", CORRELATION_ID)
                .header("X-Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static SubmitLoanApplicationResult result(boolean replayed) {
        return new SubmitLoanApplicationResult(
                APPLICATION_ID,
                SubmitLoanApplicationResult.ApplicationStatus
                        .PENDING_EVALUATION,
                SUBMITTED_AT,
                replayed
        );
    }
}

