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
 * Gets service tokens from Keycloak with the client credentials flow.
 *
 * <p>Tokens are cached in memory for each target. A token is renewed when it is missing or close to
 * expiry. This class never returns a Customer JWT.</p>
 */
@Component
final class KeycloakClientCredentialsTokenProvider implements ServiceTokenProvider {

    private final RestClient restClient;
    private final BffRuntimeProperties runtimeProperties;
    private final BffM2mTokenProperties tokenProperties;
    private final Clock clock;
    private final Map<ServiceTokenTarget, ServiceToken> cache = new ConcurrentHashMap<>();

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
     * Requests a new token and checks that it has an access token and a valid expiry.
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
     * Token fields used by the BFF. Other fields, such as {@code refresh_expires_in}, are ignored
     * on
     * purpose. The BFF asks for a new token instead of using a refresh token.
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