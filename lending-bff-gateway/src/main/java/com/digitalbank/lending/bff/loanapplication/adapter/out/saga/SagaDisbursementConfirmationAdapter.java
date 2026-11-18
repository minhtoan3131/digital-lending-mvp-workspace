package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import static com.digitalbank.lending.bff.loanapplication.adapter.out.saga
        .SagaLoanApplicationResponseReader.bool;
import static com.digitalbank.lending.bff.loanapplication.adapter.out.saga
        .SagaLoanApplicationResponseReader.exactFields;
import static com.digitalbank.lending.bff.loanapplication.adapter.out.saga
        .SagaLoanApplicationResponseReader.instant;
import static com.digitalbank.lending.bff.loanapplication.adapter.out.saga
        .SagaLoanApplicationResponseReader.require;
import static com.digitalbank.lending.bff.loanapplication.adapter.out.saga
        .SagaLoanApplicationResponseReader.text;
import static com.digitalbank.lending.bff.loanapplication.adapter.out.saga
        .SagaLoanApplicationResponseReader.uuid;

import com.digitalbank.lending.bff.loanapplication.adapter.out.saga
        .SagaLoanApplicationResponseReader.InvalidResponseException;
import com.digitalbank.lending.bff.loanapplication.application.ConfirmDisbursementCommand;
import com.digitalbank.lending.bff.loanapplication.application.ConfirmDisbursementPort;
import com.digitalbank.lending.bff.loanapplication.application.ConfirmDisbursementResult;
import com.digitalbank.lending.bff.loanapplication.application
        .DisbursementConfirmationUnavailableException;
import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationResult;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationRejectedException;
import com.digitalbank.lending.bff.loanapplication.application
        .LoanApplicationRejectedException.Reason;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenTarget;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Sends one disbursement confirmation to Saga with the verified customer context.
 *
 * <p>A success must be HTTP 202 and match the contract: the requested application, status
 * {@code DISBURSING}, a valid transaction ID and time, and a replay flag that is the same in the
 * header and in the body. A known {@code 4xx} error becomes a rejection only when its status,
 * code and retry flag agree. Every other outcome, including {@code 5xx}, is "unavailable".</p>
 *
 * <p>The adapter never retries. Saga may have saved the confirmation before the answer was lost.
 * The app sends the same idempotency key again to get the saved answer.</p>
 */
@Component
public final class SagaDisbursementConfirmationAdapter implements ConfirmDisbursementPort {

    private static final Logger log =
            LoggerFactory.getLogger(SagaDisbursementConfirmationAdapter.class);

    private static final String PATH =
            "/internal/v1/loan-applications/{loanApplicationId}/disbursements";
    private static final String REPLAYED_HEADER = "X-Idempotency-Replayed";
    private static final Set<String> BODY_FIELDS = Set.of("data", "meta");
    private static final Set<String> DATA_FIELDS = Set.of(
            "loanApplicationId", "disbursementTransactionId", "applicationStatus", "acceptedAt");
    private static final Set<String> META_FIELDS = Set.of("correlationId", "idempotencyReplayed");

    private final RestClient restClient;
    private final ServiceTokenProvider tokenProvider;
    private final SagaLoanApplicationResponseReader reader;

    public SagaDisbursementConfirmationAdapter(
            @Qualifier("sagaDisbursementConfirmationRestClient") RestClient restClient,
            ServiceTokenProvider tokenProvider,
            SagaLoanApplicationResponseReader reader) {
        this.restClient = restClient;
        this.tokenProvider = tokenProvider;
        this.reader = reader;
    }

    @Override
    public ConfirmDisbursementResult confirm(ConfirmDisbursementCommand command) {
        var context = command.requestContext();
        String correlationId = context.correlationId();
        try {
            var token = tokenProvider.getToken(ServiceTokenTarget.SAGA);
            var response = restClient.post()
                    .uri(PATH, command.loanApplicationId())
                    .header(HttpHeaders.AUTHORIZATION, token.authorizationHeaderValue())
                    .header("X-Correlation-ID", correlationId)
                    .header("X-Idempotency-Key", command.idempotencyKey().toString())
                    .header("X-Customer-Subject", context.customerIdentity().subject())
                    .header("X-Customer-Cif-Code", context.customerIdentity().cifCode())
                    .accept(MediaType.APPLICATION_JSON)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new InternalConfirmRequest(command.approvedAmount()))
                    .retrieve()
                    .toEntity(byte[].class);
            return accepted(response, command);
        } catch (RestClientResponseException exception) {
            throw mapError(exception, correlationId);
        } catch (RestClientException exception) {
            throw unavailable("transport", correlationId);
        } catch (InvalidResponseException exception) {
            throw unavailable("invalid-response", correlationId);
        } catch (ServiceTokenUnavailableException exception) {
            throw unavailable("service-token", correlationId);
        }
    }

    private ConfirmDisbursementResult accepted(
            ResponseEntity<byte[]> response,
            ConfirmDisbursementCommand command) {
        String correlationId = command.requestContext().correlationId();
        JsonNode body = reader.success(response, 202, BODY_FIELDS, correlationId);
        JsonNode data = body.get("data");
        JsonNode meta = body.get("meta");
        exactFields(data, DATA_FIELDS);
        exactFields(meta, META_FIELDS);

        require(uuid(data, "loanApplicationId").equals(command.loanApplicationId()));
        require("DISBURSING".equals(text(data, "applicationStatus")));
        require(text(meta, "correlationId").equals(correlationId));
        boolean replayed = bool(meta, "idempotencyReplayed");
        require(Boolean.valueOf(replayed).equals(replayHeader(response.getHeaders())));

        return new ConfirmDisbursementResult(
                command.loanApplicationId(),
                uuid(data, "disbursementTransactionId"),
                GetLoanApplicationResult.ApplicationStatus.DISBURSING,
                instant(data, "acceptedAt"),
                replayed);
    }

    private RuntimeException mapError(RestClientResponseException exception, String correlationId) {
        try {
            return switch (reader.error(exception, correlationId)) {
                case REQUEST_VALIDATION_FAILED -> rejected(Reason.REQUEST_VALIDATION_FAILED);
                case REQUEST_UNKNOWN_FIELD -> rejected(Reason.REQUEST_UNKNOWN_FIELD);
                case IDEMPOTENCY_KEY_REQUIRED -> rejected(Reason.IDEMPOTENCY_KEY_REQUIRED);
                case IDEMPOTENCY_KEY_INVALID -> rejected(Reason.IDEMPOTENCY_KEY_INVALID);
                case RESOURCE_NOT_FOUND -> rejected(Reason.RESOURCE_NOT_FOUND);
                case IDEMPOTENCY_PAYLOAD_CONFLICT -> rejected(Reason.IDEMPOTENCY_PAYLOAD_CONFLICT);
                case APPLICATION_STATE_CONFLICT -> rejected(Reason.APPLICATION_STATE_CONFLICT);
                case DISBURSEMENT_CONFIRMATION_INVALID ->
                        rejected(Reason.DISBURSEMENT_CONFIRMATION_INVALID);
                case CONCURRENT_UPDATE_CONFLICT -> rejected(Reason.CONCURRENT_UPDATE_CONFLICT);
                // This includes every 5xx, even 500 INTERNAL_PROCESSING_ERROR.
                default -> unavailable("unexpected-error", correlationId);
            };
        } catch (InvalidResponseException invalidResponse) {
            return unavailable("invalid-error", correlationId);
        }
    }

    private static Boolean replayHeader(HttpHeaders headers) {
        List<String> values = headers.get(REPLAYED_HEADER);
        if (values == null || values.size() != 1) {
            return null;
        }
        return switch (values.getFirst()) {
            case "true" -> true;
            case "false" -> false;
            default -> null;
        };
    }

    private static LoanApplicationRejectedException rejected(Reason reason) {
        return new LoanApplicationRejectedException(reason);
    }

    private static DisbursementConfirmationUnavailableException unavailable(
            String category,
            String correlationId) {
        log.warn("Saga disbursement confirmation is unavailable. category={} correlationId={}",
                category, correlationId);
        return new DisbursementConfirmationUnavailableException();
    }

    /** Local wire request only. It is never used as a public request or application model. */
    private record InternalConfirmRequest(long approvedAmount) {
    }
}
