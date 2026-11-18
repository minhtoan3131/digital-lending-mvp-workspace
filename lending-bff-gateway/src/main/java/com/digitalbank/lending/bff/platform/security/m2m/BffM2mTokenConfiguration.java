package com.digitalbank.lending.bff.platform.security.m2m;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * Creates the REST client that calls the Keycloak token endpoint. It is only for token requests.
 */
@Configuration
class BffM2mTokenConfiguration {

    @Bean
    RestClient bffM2mTokenRestClient(RestClient.Builder builder) {
        return builder.build();
    }
}