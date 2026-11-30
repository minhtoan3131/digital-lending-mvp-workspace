package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import static com.digitalbank.lending.bff.loanapplication.adapter.out.saga
        .SagaLoanApplicationResponseReader.bool;
import static com.digitalbank.lending.bff.loanapplication.adapter.out.saga
        .SagaLoanApplicationResponseReader.instant;
import static com.digitalbank.lending.bff.loanapplication.adapter.out.saga
        .SagaLoanApplicationResponseReader.integer;
import static com.digitalbank.lending.bff.loanapplication.adapter.out.saga
        .SagaLoanApplicationResponseReader.require;
import static com.digitalbank.lending.bff.loanapplication.adapter.out.saga
        .SagaLoanApplicationResponseReader.text;
import static com.digitalbank.lending.bff.loanapplication.adapter.out.saga
        .SagaLoanApplicationResponseReader.uuid;

import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationQuery;
import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationResult;
import com.digitalbank.lending.bff.loanapplication.application
        .GetLoanApplicationResult.ApplicationStatus;
import com.digitalbank.lending.bff.loanapplication.application.LoadLoanApplicationPort;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationQueryTimeoutException;
import com.digitalbank.lending.bff.loanapplication.application
        .LoanApplicationQueryUnavailableException;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationRejectedException;
import com.digitalbank.lending.bff.loanapplication.adapter.out.saga
        .SagaLoanApplicationResponseReader.InvalidResponseException;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenTarget;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Loads one customer application through Saga's internal read API.
 *
 * <p>The adapter sends a service token and verified customer context once.
 * A response is usable only after transport, schema, identity, amount,
 * state, and time checks pass. No partial result or guessed amount is returned.</p>
 *
 * <p>Raw request data, response data, and downstream exceptions are not logged
 * or attached to application failures.</p>
 */
@Component
public final class SagaLoanApplicationQueryAdapter implements LoadLoanApplicationPort {

    private static final String PATH = "/internal/v1/loan-applications/{loanApplicationId}";
    private static final Set<String> FIELDS = Set.of(
            "loanApplicationId", "productCode", "requestedAmount", "approvedAmount", "currency",
            "termMonths", "loanPurpose", "applicationStatus", "contractSigned", "submittedAt",
            "updatedAt", "disbursementTransactionId");

    private final RestClient restClient;
    private final ServiceTokenProvider tokenProvider;
    private final SagaLoanApplicationResponseReader reader;

    public SagaLoanApplicationQueryAdapter(
            @Qualifier("sagaLoanApplicationQueryRestClient") RestClient restClient,
            ServiceTokenProvider tokenProvider,
            SagaLoanApplicationResponseReader reader) {
        this.restClient = restClient;
        this.tokenProvider = tokenProvider;
        this.reader = reader;
    }

    /**
     * Performs one read and returns only a complete checked application view.
     *
     * @throws LoanApplicationRejectedException         for a valid read rejection
     * @throws LoanApplicationQueryTimeoutException     for a connection or read timeout
     * @throws LoanApplicationQueryUnavailableException for other unusable outcomes
     */
    @Override
    public GetLoanApplicationResult load(GetLoanApplicationQuery query) {
        var context = query.requestContext();
        try {
            var token = tokenProvider.getToken(ServiceTokenTarget.SAGA);
            var response = restClient.get()
                    .uri(PATH, query.loanApplicationId())
                    .header(HttpHeaders.AUTHORIZATION, token.authorizationHeaderValue())
                    .header("X-Correlation-ID", context.correlationId())
                    .header("X-Customer-Subject", context.customerIdentity().subject())
                    .header("X-Customer-Cif-Code", context.customerIdentity().cifCode())
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .toEntity(byte[].class);
            JsonNode body = reader.success(response, FIELDS, context.correlationId());
            return mapSuccess(body, query.loanApplicationId());
        } catch (RestClientResponseException exception) {
            throw mapError(exception, context.correlationId());
        } catch (RestClientException exception) {
            if (SagaLoanApplicationResponseReader.isTimeout(exception)) {
                throw new LoanApplicationQueryTimeoutException();
            }
            throw new LoanApplicationQueryUnavailableException();
        } catch (InvalidResponseException | ServiceTokenUnavailableException exception) {
            throw new LoanApplicationQueryUnavailableException();
        }
    }

    private static GetLoanApplicationResult mapSuccess(JsonNode body, UUID requestedId) {
        UUID loanApplicationId = uuid(body, "loanApplicationId");
        require(loanApplicationId.equals(requestedId));
        String productCode = text(body, "productCode");
        require("CONSUMER_CASH_LOAN_V1".equals(productCode));
        String currency = text(body, "currency");
        require("VND".equals(currency));
        long requestedAmount = amount(body, "requestedAmount");

        ApplicationStatus status;
        try {
            status = ApplicationStatus.valueOf(text(body, "applicationStatus"));
        } catch (IllegalArgumentException exception) {
            throw new InvalidResponseException();
        }
        Long approvedAmount = body.get("approvedAmount").isNull()
                ? null : amount(body, "approvedAmount");
        require(status.requiresApprovedAmount() == (approvedAmount != null));
        boolean contractSigned = bool(body, "contractSigned");
        require(!contractSigned || status.requiresApprovedAmount());

        long term = integer(body, "termMonths");
        require(Set.of(6L, 12L, 18L, 24L, 36L).contains(term));
        String purpose = text(body, "loanPurpose");
        require(purpose.length() <= 100 && purpose.equals(purpose.strip()));
        Instant submittedAt = instant(body, "submittedAt");
        Instant updatedAt = instant(body, "updatedAt");
        require(!updatedAt.isBefore(submittedAt));
        UUID disbursementTransactionId = body.get("disbursementTransactionId").isNull()
                ? null : uuid(body, "disbursementTransactionId");
        require(status.hasDisbursementTransaction() == (disbursementTransactionId != null));

        return new GetLoanApplicationResult(
                loanApplicationId, productCode, requestedAmount, approvedAmount, currency,
                (int) term, purpose, status, contractSigned, submittedAt, updatedAt,
                disbursementTransactionId);
    }

    private static long amount(JsonNode body, String field) {
        long value = integer(body, field);
        require(value >= 10_000_000L && value <= 100_000_000L);
        return value;
    }

    private RuntimeException mapError(RestClientResponseException exception, String correlationId) {
        try {
            return switch (reader.error(exception, correlationId)) {
                case REQUEST_VALIDATION_FAILED -> new LoanApplicationRejectedException(
                        LoanApplicationRejectedException.Reason.REQUEST_VALIDATION_FAILED);
                case RESOURCE_NOT_FOUND -> new LoanApplicationRejectedException(
                        LoanApplicationRejectedException.Reason.RESOURCE_NOT_FOUND);
                default -> new LoanApplicationQueryUnavailableException();
            };
        } catch (InvalidResponseException invalidResponse) {
            return new LoanApplicationQueryUnavailableException();
        }
    }
}
