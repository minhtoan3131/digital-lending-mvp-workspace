package com.digitalbank.lending.bff.platform.security.m2m;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * Configures the REST client used to get M2M service tokens.
 *
 * <p>This client is used by the BFF to call the Keycloak token endpoint
 * with the client credentials flow.
 *
 * <p>This client is only for service token requests. It is not used for
 * customer APIs or downstream business calls.
 */
@Configuration
class BffM2mTokenConfiguration {

    /**
     * Creates the REST client for Keycloak service token requests.
     *
     * @param builder the shared Spring REST client builder
     * @return the REST client used to request M2M service tokens
     */
    @Bean
    RestClient bffM2mTokenRestClient(RestClient.Builder builder) {
        return builder.build();
    }
}