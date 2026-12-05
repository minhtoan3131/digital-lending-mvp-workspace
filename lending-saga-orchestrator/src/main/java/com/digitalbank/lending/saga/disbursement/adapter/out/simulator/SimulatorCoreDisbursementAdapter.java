package com.digitalbank.lending.saga.disbursement.adapter.out.simulator;

import com.digitalbank.lending.saga.disbursement.application.port.out.CheckCoreStatusPort;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementPreparation;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementResult;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreDisbursementUnknownReason;
import com.digitalbank.lending.saga.disbursement.application.port.out.CoreStatusRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisburseThroughCorePort;
import com.digitalbank.lending.saga.disbursement.application.port.out.PreparedCoreDisbursement;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenOperation;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenUnavailableException;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Sends the transfer order to the Simulator core system over REST, and asks for its status.
 *
 * <p>A valid BOOKED or REJECTED answer for the same transfer confirms its outcome.
 * Other answers are {@link CoreDisbursementResult.Unknown}, including HTTP errors.
 * The adapter never resends the order, because the transfer may already be booked.</p>
 *
 * <p>{@link #prepare()} gets the service token for the order. {@link #send} uses that token and
 * does not ask for another one, so no token problem can happen after the caller saved its mark.
 * {@link #check} gets its own token with the read scope.</p>
 */
@Component
final class SimulatorCoreDisbursementAdapter
        implements DisburseThroughCorePort, CheckCoreStatusPort {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(SimulatorCoreDisbursementAdapter.class);

    private static final String PATH = "/simulator/v1/core/transactions";
    private static final String CORRELATION_ID_HEADER = "X-Correlation-ID";
    private static final String VND_CURRENCY_CODE = "704";
    private static final String BOOKED_STATUS = "BOOKED";
    private static final String REJECTED_STATUS = "REJECTED";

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
            ResponseEntity<CoreWireResponse> response = restClient.post()
                    .uri(PATH)
                    .header(HttpHeaders.AUTHORIZATION,
                            simulatorPrepared.token().authorizationHeaderValue())
                    .header(CORRELATION_ID_HEADER, request.correlationId().toString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toEntity(CoreWireResponse.class);
            return classify(response, request.coreTraceNo());
        } catch (RestClientResponseException exception) {
            return fromStatus(exception.getStatusCode(), CoreCall.TRANSFER,
                    request.coreTraceNo(), request.correlationId());
        } catch (RestClientException exception) {
            return fromClientFailure(exception);
        } catch (RuntimeException exception) {
            return fromUnexpectedFailure(exception, CoreCall.TRANSFER,
                    request.coreTraceNo(), request.correlationId());
        }
    }

    @Override
    public CoreDisbursementResult check(CoreStatusRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("request must not be null");
        }
        // A check changes nothing in the core system. Every problem becomes Unknown.
        try {
            ServiceToken token = tokenProvider.getToken(ServiceTokenOperation.CORE_STATUS_READ);
            ResponseEntity<CoreWireResponse> response = restClient.get()
                    .uri(PATH + "/{coreTraceNo}", request.coreTraceNo())
                    .header(HttpHeaders.AUTHORIZATION, token.authorizationHeaderValue())
                    .header(CORRELATION_ID_HEADER, request.correlationId().toString())
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .toEntity(CoreWireResponse.class);
            return classify(response, request.coreTraceNo());
        } catch (ServiceTokenUnavailableException exception) {
            return unknown(CoreDisbursementUnknownReason.TOKEN_UNAVAILABLE);
        } catch (RestClientResponseException exception) {
            return fromStatus(exception.getStatusCode(), CoreCall.STATUS_CHECK,
                    request.coreTraceNo(), request.correlationId());
        } catch (RestClientException exception) {
            return fromClientFailure(exception);
        } catch (RuntimeException exception) {
            return fromUnexpectedFailure(exception, CoreCall.STATUS_CHECK,
                    request.coreTraceNo(), request.correlationId());
        }
    }

    private static CoreDisbursementResult classify(
            ResponseEntity<CoreWireResponse> response, UUID coreTraceNo) {
        CoreWireResponse body = response.getBody();
        if (!response.getStatusCode().is2xxSuccessful() || body == null
                || !coreTraceNo.toString().equals(body.clientTransactionRef())) {
            return unknown(CoreDisbursementUnknownReason.INVALID_RESPONSE);
        }
        try {
            return switch (body.transactionStatus()) {
                case BOOKED_STATUS -> new CoreDisbursementResult.Booked(body.hostTransactionId());
                case REJECTED_STATUS -> {
                    JsonNode code = body.rejectionCode();
                    String rejectionCode = code == null ? null : code.textValue();
                    yield new CoreDisbursementResult.Rejected(rejectionCode);
                }
                case null, default -> unknown(CoreDisbursementUnknownReason.INVALID_RESPONSE);
            };
        } catch (IllegalArgumentException exception) {
            return unknown(CoreDisbursementUnknownReason.INVALID_RESPONSE);
        }
    }

    /**
     * For a status check, {@code 404} means that the core system has no such transfer. This is an
     * expected answer, so the adapter does not log it.
     */
    private static CoreDisbursementResult fromStatus(
            HttpStatusCode status,
            CoreCall call,
            UUID coreTraceNo,
            UUID correlationId) {
        if (call == CoreCall.STATUS_CHECK && status.isSameCodeAs(HttpStatus.NOT_FOUND)) {
            return unknown(CoreDisbursementUnknownReason.NOT_FOUND);
        }
        LOGGER.error(
                "The core system returned an error status. "
                        + "correlationId={}, coreTraceNo={}, call={}, status={}",
                correlationId,
                coreTraceNo,
                call,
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

    private static CoreDisbursementResult fromUnexpectedFailure(
            RuntimeException exception,
            CoreCall call,
            UUID coreTraceNo,
            UUID correlationId) {
        LOGGER.error(
                "A core call failed unexpectedly. "
                        + "correlationId={}, coreTraceNo={}, call={}, errorType={}",
                correlationId,
                coreTraceNo,
                call,
                exception.getClass().getSimpleName());
        return unknown(CoreDisbursementUnknownReason.TRANSPORT_FAILURE);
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

    private enum CoreCall {
        TRANSFER,
        STATUS_CHECK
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
            String transactionStatus,
            JsonNode rejectionCode) {
    }
}