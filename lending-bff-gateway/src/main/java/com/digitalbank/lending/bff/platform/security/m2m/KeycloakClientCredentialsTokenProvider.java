package com.digitalbank.lending.bff.platform.security.m2m;

import com.digitalbank.lending.bff.platform.runtime.BffRuntimeProperties;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Gets service tokens from Keycloak by using the client credentials flow.
 *
 * <p>The BFF uses this class when it needs a machine-to-machine token
 * for an outbound call to Saga or Simulator.
 *
 * <p>This class keeps tokens in memory by target service. If a cached token
 * is still usable, it returns that token. If the token is missing or near
 * expiry, it requests a new token from Keycloak.
 *
 * <p>This class must not return a Customer JWT. It only returns service
 * tokens for BFF outbound calls.
 */
@Component
final class KeycloakClientCredentialsTokenProvider implements ServiceTokenProvider {

    private final RestClient restClient;
    private final BffRuntimeProperties runtimeProperties;
    private final BffM2mTokenProperties tokenProperties;
    private final Clock clock;
    // Cache to store tokens in-memory by Target (SAGA or SIMULATOR).
    // ConcurrentHashMap is used because this Bean is a Singleton, ensuring thread-safety.
    private final Map<ServiceTokenTarget, ServiceToken> cache = new ConcurrentHashMap<>();

    /**
     * Creates the Keycloak service token provider.
     *
     * @param bffM2mTokenRestClient the REST client used to call the token endpoint
     * @param runtimeProperties runtime settings for Keycloak and the service client
     * @param tokenProperties token settings for each target service
     * @param clock the clock used to check token expiry
     */
    KeycloakClientCredentialsTokenProvider(
            RestClient bffM2mTokenRestClient,
            BffRuntimeProperties runtimeProperties,
            BffM2mTokenProperties tokenProperties,
            Clock clock
    ) {
        this.restClient = bffM2mTokenRestClient;
        this.runtimeProperties = runtimeProperties;
        this.tokenProperties = tokenProperties;
        this.clock = clock;
    }

    /**
     * Gets a valid service token for the target service.
     *
     * <p>If a cached token is still usable, this method returns it.
     * If not, this method requests a new token and stores it in the cache.
     *
     * @param target the downstream service that will receive the token
     * @return a valid service token for the target service
     * @throws ServiceTokenUnavailableException if a token cannot be created
     */
    @Override
    public ServiceToken getToken(ServiceTokenTarget target) {
        Objects.requireNonNull(target, "target must not be null");

        ServiceToken cachedToken = cache.get(target);
        Instant now = Instant.now(clock);

        if (cachedToken != null && cachedToken.isUsableAt(now, tokenProperties.refreshSkewSeconds())) {
            return cachedToken;
        }

        ServiceToken newToken = requestNewToken(target, now);
        cache.put(target, newToken);
        return newToken;
    }

    /**
     * Requests a new service token from Keycloak.
     *
     * <p>This method sends a {@code client_credentials} request to the token
     * endpoint. It checks that the response has an access token and a valid
     * expiration time.
     *
     * @param target the downstream service that will receive the token
     * @param now the current time used to calculate the expiration time
     * @return the new service token
     * @throws ServiceTokenUnavailableException if Keycloak cannot return a valid token
     */
    private ServiceToken requestNewToken(ServiceTokenTarget target, Instant now) {
        try {
            TokenEndpointResponse response = restClient
                    .post()
                    .uri(runtimeProperties.keycloak().tokenEndpoint())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(formDataFor(target))
                    .retrieve()
                    .body(TokenEndpointResponse.class);

            if (response == null || response.accessToken() == null || response.accessToken().isBlank()) {
                throw new ServiceTokenUnavailableException(
                        target,
                        "Service token endpoint returned an invalid token response"
                );
            }

            long expiresIn = response.expiresIn() == null ? 0 : response.expiresIn();
            if (expiresIn <= 0) {
                throw new ServiceTokenUnavailableException(
                        target,
                        "Service token endpoint returned an invalid expiration"
                );
            }

            return new ServiceToken(
                    response.accessToken(),
                    response.tokenType(),
                    now.plusSeconds(expiresIn)
            );
        } catch (ServiceTokenUnavailableException exception) {
            throw exception;
        } catch (IllegalArgumentException exception) {
            throw new ServiceTokenUnavailableException(
                    target,
                    "Service token endpoint returned an invalid token response"
            );
        } catch (RestClientException exception) {
            throw new ServiceTokenUnavailableException(
                    target,
                    "Unable to obtain service token from identity provider",
                    exception
            );
        }
    }

    /**
     * Creates form data for the Keycloak token request.
     *
     * <p>The request uses the {@code client_credentials} grant type.
     * It sends the BFF service client id and secret. It also sends target
     * scopes when scopes are configured.
     *
     * @param target the downstream service that needs the token
     * @return form data for the token endpoint
     */
    private LinkedMultiValueMap<String, String> formDataFor(ServiceTokenTarget target) {
        LinkedMultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", runtimeProperties.serviceClient().clientId());
        form.add("client_secret", runtimeProperties.serviceClient().clientSecret());

        List<String> scopes = tokenProperties.scopesFor(target);
        if (!scopes.isEmpty()) {
            form.add("scope", String.join(" ", scopes));
        }

        return form;
    }

    /**
     * Maps the token fields required by the BFF.
     *
     * <p>The BFF uses only the access token, token type, and access-token
     * lifetime. It does not use refresh tokens because the client credentials
     * flow requests a new access token with the service client credentials.</p>
     *
     * <p>Keycloak may include additional OAuth metadata such as
     * {@code refresh_expires_in}, {@code scope}, or {@code session_state}.
     * Those fields are intentionally ignored. Required fields are still
     * validated before the token is accepted.</p>
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record TokenEndpointResponse(
            @JsonProperty("access_token")
            String accessToken,

            @JsonProperty("token_type")
            String tokenType,

            @JsonProperty("expires_in")
            Long expiresIn
    ) {
    }
}