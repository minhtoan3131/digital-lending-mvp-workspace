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
 * Obtains and manages Machine-to-Machine (M2M) service access tokens from Keycloak using the OAuth2 {@code client_credentials} grant.
 *
 * <p><b>Security & Concurrency Guardrails:</b>
 * <ul>
 *   <li><b>Least Privilege:</b> Tokens are cached and requested per exact {@link ServiceTokenOperation} (AML, CIC, eKYC, or Rule Engine) using dedicated OAuth2 scopes.</li>
 *   <li><b>Stampede Protection:</b> {@link #getToken(ServiceTokenOperation)} is synchronized to prevent concurrent background workers from hammering Keycloak when a token expires.</li>
 *   <li><b>Safety Buffer:</b> Tokens are proactively refreshed before expiration based on a configured safety skew buffer.</li>
 *   <li><b>Credential Protection:</b> Catches raw network or parsing exceptions and translates them into safe {@link ServiceTokenUnavailableException} instances without leaking client secrets or raw response bodies.</li>
 * </ul>
 */
@Component
final class KeycloakClientCredentialsTokenProvider implements ServiceTokenProvider {

    private final RestClient restClient;
    private final SagaRuntimeProperties runtimeProperties;
    private final SagaServiceTokenProperties tokenProperties;
    private final Clock clock;
    private final Map<ServiceTokenOperation, ServiceToken> cache =
            new EnumMap<>(ServiceTokenOperation.class);

    /**
     * Constructs the Keycloak M2M token provider instance.
     *
     * @param restClient Isolated REST client dedicated to token acquisition.
     * @param runtimeProperties System properties containing Keycloak token endpoint and client credentials.
     * @param tokenProperties Settings for refresh skew and operation-specific scopes.
     * @param clock Time source used for checking token expiration.
     */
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
     * Retrieves a valid M2M service token for the specified provider operation.
     *
     * <p>Returns a cached token if it is still valid beyond the safety skew buffer. Otherwise,
     * requests a new token from Keycloak and updates the cache.</p>
     *
     * @param operation The target provider operation (must not be {@code null}).
     * @return A valid, unexpired {@link ServiceToken}.
     * @throws IllegalArgumentException if {@code operation} is {@code null}.
     * @throws ServiceTokenUnavailableException if Keycloak fails to issue a usable token.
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

    /**
     * Executes the HTTP POST request to Keycloak to fetch a new OAuth2 client-credentials token.
     *
     * @param operation The targeted provider operation to lookup the scope for.
     * @param now The current timestamp used to calculate expiration.
     * @return A newly issued {@link ServiceToken}.
     * @throws ServiceTokenUnavailableException if the token endpoint returns an error, null, or invalid token data.
     */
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

    /**
     * Constructs the URL-encoded form data required for Keycloak OAuth2 client_credentials grant.
     *
     * @param operation The provider operation to lookup the exact scope for.
     * @return Multi-value map representing the {@code application/x-www-form-urlencoded} request body.
     */
    private LinkedMultiValueMap<String, String> formData(ServiceTokenOperation operation) {
        LinkedMultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", runtimeProperties.serviceClient().clientId());
        form.add("client_secret", runtimeProperties.serviceClient().clientSecret());
        form.add("scope", tokenProperties.scopeFor(operation));
        return form;
    }

    /**
     * DTO representing the OAuth2 JSON response from the Keycloak token endpoint.
     *
     * @param accessToken The raw OAuth2 access token string.
     * @param tokenType The authorization scheme (e.g., "Bearer").
     * @param expiresIn Token validity duration in seconds.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    private record TokenEndpointResponse(
            @JsonProperty("access_token") String accessToken,
            @JsonProperty("token_type") String tokenType,
            @JsonProperty("expires_in") Long expiresIn) {
    }
}