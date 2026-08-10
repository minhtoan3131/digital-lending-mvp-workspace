package com.digitalbank.lending.saga.underwriting.adapter.out.simulator;

import com.digitalbank.lending.saga.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenOperation;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenProvider;
import com.digitalbank.lending.saga.platform.security.m2m.ServiceTokenUnavailableException;
import com.digitalbank.lending.saga.underwriting.application.port.out.*;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Low-level REST client that executes HTTP calls and handles header propagation and error mapping.
 * <p>
 * Manages service token retrieval, correlation ID forwarding, and translates HTTP transport
 * failures into operational exceptions or canonical provider uncertainties.
 */
@Component
final class SimulatorRestWireClient {

    private final RestClient restClient;
    private final ServiceTokenProvider tokenProvider;

    SimulatorRestWireClient(
            @Qualifier("underwritingSimulatorRestClient") RestClient restClient,
            ServiceTokenProvider tokenProvider) {
        this.restClient = restClient;
        this.tokenProvider = tokenProvider;
    }

    <T> T post(
            String path,
            ServiceTokenOperation operation,
            UUID correlationId,
            Object request,
            Class<T> responseType) {
        ServiceToken token;
        try {
            token = tokenProvider.getToken(operation);
        } catch (ServiceTokenUnavailableException exception) {
            throw operational(
                    UnderwritingProviderErrorCode.SERVICE_TOKEN_UNAVAILABLE,
                    exception);
        }

        try {
            T response = restClient.post()
                    .uri(path)
                    .header(HttpHeaders.AUTHORIZATION, token.authorizationHeaderValue())
                    .header("X-Correlation-ID", correlationId.toString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(responseType);
            if (response == null) {
                throw new SimulatorProviderUncertaintyException();
            }
            return response;
        } catch (UnderwritingProviderOperationalException
                 | SimulatorProviderUncertaintyException exception) {
            throw exception;
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().is5xxServerError()) {
                throw new SimulatorProviderUncertaintyException(exception);
            }
            UnderwritingProviderErrorCode code = exception.getStatusCode().value() == 401
                    || exception.getStatusCode().value() == 403
                    ? UnderwritingProviderErrorCode.PROVIDER_AUTHENTICATION_FAILED
                    : UnderwritingProviderErrorCode.PROVIDER_REQUEST_REJECTED;
            throw operational(code, exception);
        } catch (RestClientException exception) {
            // Timeout, transport failure and malformed success are uncertainty.
            throw new SimulatorProviderUncertaintyException(exception);
        } catch (IllegalArgumentException exception) {
            throw operational(
                    UnderwritingProviderErrorCode.PROVIDER_CLIENT_FAILURE,
                    exception);
        }
    }

    private static UnderwritingProviderOperationalException operational(
            UnderwritingProviderErrorCode code,
            Throwable cause) {
        return new UnderwritingProviderOperationalException(code, cause);
    }
}

