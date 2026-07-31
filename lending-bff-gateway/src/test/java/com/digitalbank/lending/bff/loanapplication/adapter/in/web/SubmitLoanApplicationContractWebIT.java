package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.APPLICATION_ID;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.CORRELATION_ID;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.IDEMPOTENCY_KEY;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.PATH;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.SUBMITTED_AT;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.authorizedRequest;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.result;
import static com.digitalbank.lending.bff.loanapplication.adapter.in.web
        .SubmitLoanApplicationWebTestFixtures.validBody;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.digitalbank.lending.bff.AbstractBffWebIntegrationTest;
import com.digitalbank.lending.bff.loanapplication.application.SagaLoanApplicationSubmissionPort;
import com.digitalbank.lending.bff.loanapplication.application.SubmissionRejectedException;
import com.digitalbank.lending.bff.loanapplication.application.SubmissionUnavailableException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Protects the public HTTP response contract for loan application submission.
 *
 * <p>These tests focus on status codes, response fields, headers, and safe
 * mapping of application outcomes. Validation and security rules are tested
 * by separate specialized classes.</p>
 */
class   SubmitLoanApplicationContractWebIT extends AbstractBffWebIntegrationTest {

    @MockitoBean
    private SagaLoanApplicationSubmissionPort submissionPort;

    /**
     * Verifies the exact public acceptance envelope and headers.
     */
    @Test
    void submit_ShouldReturnPublicAcceptedContract_WhenApplicationIsAccepted()
            throws Exception {
        given(submissionPort.submit(any())).willReturn(result(false));

        mockMvc.perform(authorizedRequest(validBody(), IDEMPOTENCY_KEY))
                .andExpect(status().isAccepted())
                .andExpect(header().string(
                        HttpHeaders.LOCATION,
                        PATH + "/" + APPLICATION_ID))
                .andExpect(header().string("X-Correlation-ID", CORRELATION_ID))
                .andExpect(header().string("X-Idempotency-Replayed", "false"))
                .andExpect(jsonPath("$.data.loanApplicationId")
                        .value(APPLICATION_ID.toString()))
                .andExpect(jsonPath("$.data.applicationStatus")
                        .value("PENDING_EVALUATION"))
                .andExpect(jsonPath("$.data.submittedAt")
                        .value(SUBMITTED_AT.toString()))
                .andExpect(jsonPath("$.meta.correlationId")
                        .value(CORRELATION_ID))
                .andExpect(jsonPath("$.meta.idempotencyReplayed").value(false))
                .andExpect(jsonPath("$.customerSubject").doesNotExist())
                .andExpect(jsonPath("$.requestHash").doesNotExist());
    }

    /**
     * Verifies stable Location and replay markers for a Saga replay.
     */
    @Test
    void submit_ShouldReturnSameLocationAndReplayMarkers_WhenSagaReplays()
            throws Exception {
        given(submissionPort.submit(any())).willReturn(result(true));

        mockMvc.perform(authorizedRequest(validBody(), IDEMPOTENCY_KEY))
                .andExpect(status().isAccepted())
                .andExpect(header().string(
                        HttpHeaders.LOCATION,
                        PATH + "/" + APPLICATION_ID))
                .andExpect(header().string("X-Idempotency-Replayed", "true"))
                .andExpect(jsonPath("$.meta.idempotencyReplayed").value(true))
                .andExpect(jsonPath("$.data.submittedAt")
                        .value(SUBMITTED_AT.toString()));
    }

    /**
     * Verifies that an in-progress result preserves the safe retry delay.
     */
    @Test
    void submit_ShouldPreserveRetryAfter_WhenRequestIsAlreadyProcessing()
            throws Exception {
        given(submissionPort.submit(any())).willThrow(
                new SubmissionRejectedException(
                        SubmissionRejectedException.Reason
                                .IDEMPOTENCY_REQUEST_IN_PROGRESS,
                        2));

        mockMvc.perform(authorizedRequest(validBody(), IDEMPOTENCY_KEY))
                .andExpect(status().isConflict())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "2"))
                .andExpect(jsonPath("$.error.code")
                        .value("IDEMPOTENCY_REQUEST_IN_PROGRESS"))
                .andExpect(jsonPath("$.error.retryable").value(true));
    }

    /**
     * Verifies the public conflict contract for a reused key and new payload.
     */
    @Test
    void submit_ShouldReturnConflict_WhenKeyWasUsedWithDifferentData()
            throws Exception {
        given(submissionPort.submit(any())).willThrow(
                new SubmissionRejectedException(
                        SubmissionRejectedException.Reason
                                .IDEMPOTENCY_PAYLOAD_CONFLICT));

        mockMvc.perform(authorizedRequest(validBody(), IDEMPOTENCY_KEY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code")
                        .value("IDEMPOTENCY_PAYLOAD_CONFLICT"))
                .andExpect(jsonPath("$.error.retryable").value(false));
    }

    /**
     * Verifies that an unusable Saga result becomes safe retryable unavailability.
     */
    @Test
    void submit_ShouldReturnSafeUnavailable_WhenSagaResultIsUnusable()
            throws Exception {
        given(submissionPort.submit(any())).willThrow(
                new SubmissionUnavailableException());

        mockMvc.perform(authorizedRequest(validBody(), IDEMPOTENCY_KEY))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code")
                        .value("SERVICE_TEMPORARILY_UNAVAILABLE"))
                .andExpect(jsonPath("$.error.retryable").value(true))
                .andExpect(jsonPath("$.error.message")
                        .value("The service is temporarily unavailable"));
    }
}
