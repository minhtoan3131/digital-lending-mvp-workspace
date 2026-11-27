package com.digitalbank.lending.saga.disbursement.adapter.out.simulator;

import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementPreparation;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementUnknownReason;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisburseThroughCorePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.PreparedCoreDisbursement;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenOperation;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenUnavailableException;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Sends the transfer order to the Simulator core system over REST.
 *
 * <p>Only a valid BOOKED answer is {@link CoreDisbursementResult.Booked}. Every other answer is
 * {@link CoreDisbursementResult.Unknown}, even a {@code 4xx} status. The adapter never sends
 * again, because the core system may already have booked the transfer.</p>
 *
 * <p>{@link #prepare()} gets the service token. {@link #send} uses that token and does not ask
 * for another one, so no token problem can happen after the caller saved its mark.</p>
 */
@Component
final class SimulatorCoreDisbursementAdapter implements DisburseThroughCorePort {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(SimulatorCoreDisbursementAdapter.class);

    private static final String PATH = "/simulator/v1/core/transactions";
    private static final String CORRELATION_ID_HEADER = "X-Correlation-ID";
    private static final String VND_CURRENCY_CODE = "704";
    private static final String BOOKED_STATUS = "BOOKED";

    private final RestClient restClient;
    private final ServiceTokenProvider tokenProvider;

    SimulatorCoreDisbursementAdapter(
            @Qualifier("disbursementSimulatorRestClient") RestClient restClient,
            ServiceTokenProvider tokenProvider) {
        this.restClient = restClient;
        this.tokenProvider = tokenProvider;
    }

    @Override
    public CoreDisbursementPreparation prepare() {
        try {
            ServiceToken token = tokenProvider.getToken(ServiceTokenOperation.CORE_DISBURSE);
            return new CoreDisbursementPreparation.Ready(
                    new SimulatorPreparedCoreDisbursement(token));
        } catch (ServiceTokenUnavailableException exception) {
            return new CoreDisbursementPreparation.Unavailable();
        }
    }

    @Override
    public CoreDisbursementResult send(
            PreparedCoreDisbursement prepared,
            CoreDisbursementRequest request) {
        if (!(prepared instanceof SimulatorPreparedCoreDisbursement simulatorPrepared)) {
            throw new IllegalArgumentException("prepared must be made by this adapter");
        }
        CoreWireRequest body = new CoreWireRequest(
                request.coreTraceNo().toString(),
                request.settlementAccountId(),
                request.approvedAmount(),
                VND_CURRENCY_CODE);

        // From here the order may reach the core system. Every problem must become Unknown.
        try {
            CoreWireResponse response = restClient.post()
                    .uri(PATH)
                    .header(HttpHeaders.AUTHORIZATION,
                            simulatorPrepared.token().authorizationHeaderValue())
                    .header(CORRELATION_ID_HEADER, request.correlationId().toString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(CoreWireResponse.class);
            return classify(response, request);
        } catch (RestClientResponseException exception) {
            return fromStatus(exception.getStatusCode(), request);
        } catch (RestClientException exception) {
            return fromClientFailure(exception);
        } catch (RuntimeException exception) {
            LOGGER.error(
                    "Sending to the core system failed unexpectedly. "
                            + "correlationId={}, coreTraceNo={}, errorType={}",
                    request.correlationId(),
                    request.coreTraceNo(),
                    exception.getClass().getSimpleName());
            return unknown(CoreDisbursementUnknownReason.TRANSPORT_FAILURE);
        }
    }

    private static CoreDisbursementResult classify(
            CoreWireResponse response,
            CoreDisbursementRequest request) {
        if (response == null
                || !BOOKED_STATUS.equals(response.transactionStatus())
                || !request.coreTraceNo().toString().equals(response.clientTransactionRef())) {
            return unknown(CoreDisbursementUnknownReason.INVALID_RESPONSE);
        }
        try {
            return new CoreDisbursementResult.Booked(response.hostTransactionId());
        } catch (IllegalArgumentException exception) {
            return unknown(CoreDisbursementUnknownReason.INVALID_RESPONSE);
        }
    }

    private static CoreDisbursementResult fromStatus(
            HttpStatusCode status,
            CoreDisbursementRequest request) {
        LOGGER.error(
                "The core system returned an error status. "
                        + "correlationId={}, coreTraceNo={}, status={}",
                request.correlationId(),
                request.coreTraceNo(),
                status.value());
        return unknown(status.is4xxClientError()
                ? CoreDisbursementUnknownReason.PROVIDER_REJECTED
                : CoreDisbursementUnknownReason.PROVIDER_ERROR);
    }

    /**
     * A timeout can appear while waiting for the headers or while reading the body. In both cases
     * the timeout is somewhere in the cause chain.
     */
    private static CoreDisbursementResult fromClientFailure(RestClientException exception) {
        if (hasTimeoutCause(exception)) {
            return unknown(CoreDisbursementUnknownReason.TIMEOUT);
        }
        if (exception instanceof ResourceAccessException) {
            return unknown(CoreDisbursementUnknownReason.TRANSPORT_FAILURE);
        }
        return unknown(CoreDisbursementUnknownReason.INVALID_RESPONSE);
    }

    private static boolean hasTimeoutCause(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException) {
                return true;
            }
        }
        return false;
    }

    private static CoreDisbursementResult unknown(CoreDisbursementUnknownReason reason) {
        return new CoreDisbursementResult.Unknown(reason);
    }

    private record SimulatorPreparedCoreDisbursement(ServiceToken token)
            implements PreparedCoreDisbursement {
    }

    private record CoreWireRequest(
            String clientTransactionRef,
            String creditAccountRef,
            long transactionAmount,
            String currencyCode) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record CoreWireResponse(
            String clientTransactionRef,
            String hostTransactionId,
            String transactionStatus) {
    }
}
