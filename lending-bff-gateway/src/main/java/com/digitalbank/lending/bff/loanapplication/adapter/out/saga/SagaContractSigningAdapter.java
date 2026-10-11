package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import static com.digitalbank.lending.bff.loanapplication.adapter.out.saga
        .SagaLoanApplicationResponseReader.bool;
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
import com.digitalbank.lending.bff.loanapplication.application.ContractSigningUnavailableException;
import com.digitalbank.lending.bff.loanapplication.application.LoanApplicationRejectedException;
import com.digitalbank.lending.bff.loanapplication.application
        .LoanApplicationRejectedException.Reason;
import com.digitalbank.lending.bff.loanapplication.application.SignLoanContractCommand;
import com.digitalbank.lending.bff.loanapplication.application.SignLoanContractPort;
import com.digitalbank.lending.bff.loanapplication.application.SignLoanContractResult;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenTarget;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Sends one contract signing attempt to Saga using verified customer context.
 *
 * <p>A successful result must identify the requested application and exact
 * version, confirm signing, and contain a valid persisted signing time.</p>
 *
 * <p>Timeouts, transport failures, invalid responses, and server errors are
 * uncertain outcomes. The adapter never retries, generates a signing time,
 * logs an OTP, or exposes a raw downstream exception.</p>
 */
@Component
public final class SagaContractSigningAdapter implements SignLoanContractPort {

    private static final String PATH =
            "/internal/v1/loan-applications/{loanApplicationId}/contract-signatures";
    private static final Set<String> FIELDS = Set.of(
            "loanApplicationId", "contractVersion", "contractSigned", "contractSignedAt");

    private final RestClient restClient;
    private final ServiceTokenProvider tokenProvider;
    private final SagaLoanApplicationResponseReader reader;

    public SagaContractSigningAdapter(
            @Qualifier("sagaContractSigningRestClient") RestClient restClient,
            ServiceTokenProvider tokenProvider,
            SagaLoanApplicationResponseReader reader) {
        this.restClient = restClient;
        this.tokenProvider = tokenProvider;
        this.reader = reader;
    }

    /**
     * Returns a checked persisted result or a safe failure for one POST.
     *
     * @throws LoanApplicationRejectedException for a fully validated known rejection
     * @throws ContractSigningUnavailableException when the outcome cannot be trusted;
     *         this does not prove that Saga did not commit
     */
    @Override
    public SignLoanContractResult sign(SignLoanContractCommand command) {
        var context = command.requestContext();
        try {
            var token = tokenProvider.getToken(ServiceTokenTarget.SAGA);
            var response = restClient.post()
                    .uri(PATH, command.loanApplicationId())
                    .header(HttpHeaders.AUTHORIZATION, token.authorizationHeaderValue())
                    .header("X-Correlation-ID", context.correlationId())
                    .header("X-Customer-Subject", context.customerIdentity().subject())
                    .header("X-Customer-Cif-Code", context.customerIdentity().cifCode())
                    .accept(MediaType.APPLICATION_JSON)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new InternalSignRequest(command.contractVersion(), command.otpCode()))
                    .retrieve()
                    .toEntity(byte[].class);
            JsonNode body = reader.success(response, FIELDS, context.correlationId());
            require(uuid(body, "loanApplicationId").equals(command.loanApplicationId()));
            require(text(body, "contractVersion").equals(command.contractVersion()));
            require(bool(body, "contractSigned"));
            return new SignLoanContractResult(
                    command.loanApplicationId(), command.contractVersion(), true,
                    instant(body, "contractSignedAt"));
        } catch (RestClientResponseException exception) {
            throw mapError(exception, context.correlationId());
        } catch (RestClientException | InvalidResponseException
                 | ServiceTokenUnavailableException exception) {
            // The signing outcome may already be committed. Never send a second POST here.
            throw new ContractSigningUnavailableException();
        }
    }

    private RuntimeException mapError(RestClientResponseException exception, String correlationId) {
        try {
            return switch (reader.error(exception, correlationId)) {
                case REQUEST_VALIDATION_FAILED -> rejected(Reason.REQUEST_VALIDATION_FAILED);
                case REQUEST_UNKNOWN_FIELD -> rejected(Reason.REQUEST_UNKNOWN_FIELD);
                case RESOURCE_NOT_FOUND -> rejected(Reason.RESOURCE_NOT_FOUND);
                case APPLICATION_STATE_CONFLICT -> rejected(Reason.APPLICATION_STATE_CONFLICT);
                case CONCURRENT_UPDATE_CONFLICT -> rejected(Reason.CONCURRENT_UPDATE_CONFLICT);
                case OTP_VERIFICATION_FAILED -> rejected(Reason.OTP_VERIFICATION_FAILED);
                default -> new ContractSigningUnavailableException();
            };
        } catch (InvalidResponseException invalidResponse) {
            return new ContractSigningUnavailableException();
        }
    }

    private static LoanApplicationRejectedException rejected(Reason reason) {
        return new LoanApplicationRejectedException(reason);
    }

    /** Local wire request only; it is never reused as a public request or application model. */
    private record InternalSignRequest(String contractVersion, String otpCode) {
        @Override
        public String toString() {
            return "InternalSignRequest[contractVersion=" + contractVersion + ", otpCode=REDACTED]";
        }
    }
}
