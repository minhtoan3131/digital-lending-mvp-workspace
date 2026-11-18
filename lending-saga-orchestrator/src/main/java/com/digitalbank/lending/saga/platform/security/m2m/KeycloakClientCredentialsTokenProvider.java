package com.digitalbank.lending.saga.platform.security.m2m;

import com.digitalbank.lending.saga.platform.runtime.SagaRuntimeProperties;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Gets service tokens from Keycloak with the OAuth2 {@code client_credentials} grant.
 *
 * <p>Tokens are cached per {@link ServiceTokenOperation}, each with its own scope. Refresh starts
 * before expiry, using a safety skew. {@code getToken} is synchronized so workers do not call
 * Keycloak all at once when a token expires. Raw network and parsing errors become
 * {@link ServiceTokenUnavailableException}, without client secrets or response bodies.</p>
 */
@Component
final class KeycloakClientCredentialsTokenProvider implements ServiceTokenProvider {

    private final RestClient restClient;
    private final SagaRuntimeProperties runtimeProperties;
    private final SagaServiceTokenProperties tokenProperties;
    private final Clock clock;
    private final Map<ServiceTokenOperation, ServiceToken> cache =
            new EnumMap<>(ServiceTokenOperation.class);

    KeycloakClientCredentialsTokenProvider(
            @Qualifier("sagaServiceTokenRestClient") RestClient restClient,
            SagaRuntimeProperties runtimeProperties,
            SagaServiceTokenProperties tokenProperties,
            Clock clock) {
        this.restClient = restClient;
        this.runtimeProperties = runtimeProperties;
        this.tokenProperties = tokenProperties;
        this.clock = clock;
    }

    /**
     * Returns a cached token while it is valid beyond the safety skew. Otherwise requests a new
     * one.
     *
     * @throws IllegalArgumentException if {@code operation} is {@code null}
     * @throws ServiceTokenUnavailableException if Keycloak does not issue a usable token
     */
    @Override
    public synchronized ServiceToken getToken(ServiceTokenOperation operation) {
        if (operation == null) {
            throw new IllegalArgumentException("operation must not be null");
        }

        Instant now = Instant.now(clock);
        ServiceToken cached = cache.get(operation);
        if (cached != null
                && cached.isUsableAt(now, tokenProperties.refreshSkewSeconds())) {
            return cached;
        }

        ServiceToken token = requestToken(operation, now);
        cache.put(operation, token);
        return token;
    }

    private ServiceToken requestToken(ServiceTokenOperation operation, Instant now) {
        try {
            TokenEndpointResponse response = restClient.post()
                    .uri(runtimeProperties.keycloak().tokenEndpoint())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(formData(operation))
                    .retrieve()
                    .body(TokenEndpointResponse.class);

            if (response == null
                    || response.accessToken() == null
                    || response.accessToken().isBlank()
                    || response.expiresIn() == null
                    || response.expiresIn() <= tokenProperties.refreshSkewSeconds()) {
                throw new ServiceTokenUnavailableException(
                        "Identity provider returned an unusable service token");
            }

            return new ServiceToken(
                    response.accessToken(),
                    response.tokenType(),
                    now.plusSeconds(response.expiresIn()));
        } catch (ServiceTokenUnavailableException exception) {
            throw exception;
        } catch (IllegalArgumentException exception) {
            throw new ServiceTokenUnavailableException(
                    "Identity provider returned an invalid service token", exception);
        } catch (RestClientException exception) {
            throw new ServiceTokenUnavailableException(
                    "Unable to obtain a service token", exception);
        }
    }

    private LinkedMultiValueMap<String, String> formData(ServiceTokenOperation operation) {
        LinkedMultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", runtimeProperties.serviceClient().clientId());
        form.add("client_secret", runtimeProperties.serviceClient().clientSecret());
        form.add("scope", tokenProperties.scopeFor(operation));
        return form;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record TokenEndpointResponse(
            @JsonProperty("access_token") String accessToken,
            @JsonProperty("token_type") String tokenType,
            @JsonProperty("expires_in") Long expiresIn) {
    }
}