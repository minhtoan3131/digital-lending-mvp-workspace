package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import com.digitalbank.lending.bff.loanapplication.application.SagaLoanApplicationSubmissionPort;
import com.digitalbank.lending.bff.loanapplication.application.SubmitLoanApplicationCommand;
import com.digitalbank.lending.bff.loanapplication.application.SubmitLoanApplicationResult;
import com.digitalbank.lending.bff.loanapplication.application.SubmissionRejectedException;
import com.digitalbank.lending.bff.loanapplication.application.SubmissionUnavailableException;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenTarget;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Submits loan applications to the Saga internal API.
 *
 * <p>The adapter obtains a service token for Saga and sends verified customer
 * identity through trusted internal headers. It never forwards the Customer
 * JWT received by the public BFF endpoint.</p>
 *
 * <p>The adapter acts as a Soft ACL. It accepts only HTTP 202 responses with
 * a valid application ID, the expected initial status, a submission time, and
 * matching replay signals in the header and body.</p>
 *
 * <p>Known Saga errors become safe application exceptions. Malformed
 * responses, unknown errors, and transport failures become a safe unavailable
 * result. Raw downstream bodies and exception messages are not exposed.</p>

 * <p>The adapter makes exactly one HTTP attempt. It does not retry because
 * Saga may have committed the submission before the connection failed.</p>
 */
@Component
public final class SagaLoanApplicationSubmissionAdapter
        implements SagaLoanApplicationSubmissionPort {

    private static final Logger log =
            LoggerFactory.getLogger(SagaLoanApplicationSubmissionAdapter.class);

    private static final String PATH = "/internal/v1/loan-applications";
    private static final String CORRELATION_HEADER = "X-Correlation-ID";
    private static final String IDEMPOTENCY_KEY_HEADER = "X-Idempotency-Key";
    private static final String CUSTOMER_SUBJECT_HEADER = "X-Customer-Subject";
    private static final String CUSTOMER_CIF_HEADER = "X-Customer-Cif-Code";
    private static final String REPLAYED_HEADER = "X-Idempotency-Replayed";
    private static final int MAX_RETRY_AFTER_SECONDS = 300;

    private final RestClient restClient;
    private final ServiceTokenProvider tokenProvider;
    private final ObjectMapper objectMapper;

    public SagaLoanApplicationSubmissionAdapter(
            @Qualifier("sagaSubmissionRestClient") RestClient restClient,
            ServiceTokenProvider tokenProvider,
            ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.tokenProvider = tokenProvider;
        this.objectMapper = objectMapper;
    }

    /**
     * Sends one application submission to Saga.
     *
     * @param command verified identity, idempotency key, and business input
     * @return a usable Saga acceptance mapped to the BFF application model
     * @throws SubmissionRejectedException for a known rejection
     * @throws SubmissionUnavailableException when no usable result
     *         can be obtained safely
     */
    @Override
    public SubmitLoanApplicationResult submit(SubmitLoanApplicationCommand command) {
        ServiceToken token = tokenProvider.getToken(ServiceTokenTarget.SAGA);

        try {
            ResponseEntity<InternalSubmitResponse> response = restClient.post()
                    .uri(PATH)
                    .header(HttpHeaders.AUTHORIZATION, token.authorizationHeaderValue())
                    .header(CORRELATION_HEADER, command.requestContext().correlationId())
                    .header(IDEMPOTENCY_KEY_HEADER, command.idempotencyKey().toString())
                    .header(
                            CUSTOMER_SUBJECT_HEADER,
                            command.requestContext().customerIdentity().subject())
                    .header(
                            CUSTOMER_CIF_HEADER,
                            command.requestContext().customerIdentity().cifCode())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(InternalSubmitRequest.from(command))
                    .retrieve()
                    .toEntity(InternalSubmitResponse.class);

            return mapSuccess(response, command.requestContext().correlationId());
        } catch (RestClientResponseException exception) {
            throw mapError(exception, command.requestContext().correlationId());
        } catch (ResourceAccessException exception) {
            throw unavailable("transport", command.requestContext().correlationId());
        } catch (RestClientException exception) {
            throw unavailable("invalid-response", command.requestContext().correlationId());
        }
        // Do not catch every RuntimeException. Service-token failures and
        // programming errors must keep their established error handling.
    }

    private static SubmitLoanApplicationResult mapSuccess(
            ResponseEntity<InternalSubmitResponse> response,
            String correlationId) {
        InternalSubmitResponse body = response.getBody();
        Boolean replayedHeader = parseReplayHeader(response.getHeaders());

        if (response.getStatusCode() != HttpStatus.ACCEPTED
                || body == null
                || body.loanApplicationId() == null
                || !"PENDING_EVALUATION".equals(body.applicationStatus())
                || body.submittedAt() == null
                || replayedHeader == null
                || replayedHeader != body.idempotencyReplayed()) {
            throw unavailable("unusable-success", correlationId);
        }

        return new SubmitLoanApplicationResult(
                body.loanApplicationId(),
                SubmitLoanApplicationResult.ApplicationStatus.PENDING_EVALUATION,
                body.submittedAt(),
                body.idempotencyReplayed());
    }

    private RuntimeException mapError(
            RestClientResponseException exception,
            String correlationId) {
        InternalErrorResponse body;
        try {
            body = objectMapper.readValue(
                    exception.getResponseBodyAsByteArray(),
                    InternalErrorResponse.class);
        } catch (IOException parsingFailure) {
            return unavailable("malformed-error", correlationId);
        }

        if (body == null
                || body.error() == null
                || body.error().code() == null
                || body.meta() == null
                || !correlationId.equals(body.meta().correlationId())) {
            return unavailable("unusable-error", correlationId);
        }

        String code = body.error().code();
        int status = exception.getStatusCode().value();

        return switch (code) {
            case "REQUEST_VALIDATION_FAILED" -> rejection(
                    status,
                    400,
                    SubmissionRejectedException.Reason.REQUEST_VALIDATION_FAILED,
                    correlationId);
            case "REQUEST_UNKNOWN_FIELD" -> rejection(
                    status,
                    400,
                    SubmissionRejectedException.Reason.REQUEST_UNKNOWN_FIELD,
                    correlationId);
            case "IDEMPOTENCY_KEY_REQUIRED" -> rejection(
                    status,
                    400,
                    SubmissionRejectedException.Reason.IDEMPOTENCY_KEY_REQUIRED,
                    correlationId);
            case "IDEMPOTENCY_KEY_INVALID" -> rejection(
                    status,
                    400,
                    SubmissionRejectedException.Reason.IDEMPOTENCY_KEY_INVALID,
                    correlationId);
            case "IDEMPOTENCY_PAYLOAD_CONFLICT" -> rejection(
                    status,
                    409,
                    SubmissionRejectedException.Reason.IDEMPOTENCY_PAYLOAD_CONFLICT,
                    correlationId);
            case "IDEMPOTENCY_REQUEST_IN_PROGRESS" ->
                    inProgressRejection(exception, status, correlationId);
            default -> unavailable("unknown-error", correlationId);
        };
    }

    private static RuntimeException rejection(
            int actualStatus,
            int expectedStatus,
            SubmissionRejectedException.Reason reason,
            String correlationId) {
        if (actualStatus != expectedStatus) {
            return unavailable("inconsistent-error", correlationId);
        }
        return new SubmissionRejectedException(reason);
    }

    private static RuntimeException inProgressRejection(
            RestClientResponseException exception,
            int actualStatus,
            String correlationId) {
        Integer retryAfter = parseRetryAfter(exception.getResponseHeaders());
        if (actualStatus != 409 || retryAfter == null) {
            return unavailable("inconsistent-in-progress", correlationId);
        }

        return new SubmissionRejectedException(
                SubmissionRejectedException.Reason.IDEMPOTENCY_REQUEST_IN_PROGRESS,
                retryAfter);
    }

    private static Boolean parseReplayHeader(HttpHeaders headers) {
        List<String> values = headers.get(REPLAYED_HEADER);
        if (values == null || values.size() != 1) {
            return null;
        }
        return switch (values.get(0)) {
            case "true" -> true;
            case "false" -> false;
            default -> null;
        };
    }

    private static Integer parseRetryAfter(HttpHeaders headers) {
        if (headers == null) {
            return null;
        }

        List<String> values = headers.get(HttpHeaders.RETRY_AFTER);
        if (values == null || values.size() != 1) {
            return null;
        }

        try {
            int seconds = Integer.parseInt(values.getFirst());
            return seconds >= 1 && seconds <= MAX_RETRY_AFTER_SECONDS ? seconds : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static SubmissionUnavailableException unavailable(
            String category,
            String correlationId) {
        log.warn(
                "Saga application submission is unavailable. category={} correlationId={}",
                category,
                correlationId);
        return new SubmissionUnavailableException();
    }

    /**
     * Defines the private Saga request wire model.
     */
    private record InternalSubmitRequest(
            String productCode,
            long requestedAmount,
            int termMonths,
            String loanPurpose,
            String settlementAccountId,
            List<InternalDocumentReference> documents) {

        private static InternalSubmitRequest from(SubmitLoanApplicationCommand command) {
            List<InternalDocumentReference> documents = command.documents().stream()
                    .map(document -> new InternalDocumentReference(
                            document.documentId(),
                            document.documentType().name()))
                    .toList();

            return new InternalSubmitRequest(
                    command.productCode(),
                    command.requestedAmount(),
                    command.termMonths(),
                    command.loanPurpose(),
                    command.settlementAccountId(),
                    documents);
        }
    }

    private record InternalDocumentReference(String documentId, String documentType) {
    }

    /**
     * Defines the private Saga success wire model.
     */
    private record InternalSubmitResponse(
            UUID loanApplicationId,
            String applicationStatus,
            Instant submittedAt,
            boolean idempotencyReplayed) {
    }

    /**
     * Defines the private Saga error wire model.
     *
     * <p>The BFF reads the stable code only after the whole safe error shape
     * can be parsed. It never maps behavior from the message text.</p>
     */
    private record InternalErrorResponse(InternalError error, InternalErrorMeta meta) {
    }

    private record InternalError(
            String code,
            String message,
            boolean retryable,
            List<InternalErrorDetail> details) {
    }

    private record InternalErrorDetail(String field, String reason) {
    }

    private record InternalErrorMeta(String correlationId, Instant timestamp) {
    }
}

