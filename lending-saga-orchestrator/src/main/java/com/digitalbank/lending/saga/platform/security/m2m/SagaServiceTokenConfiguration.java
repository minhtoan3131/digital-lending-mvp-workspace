package com.digitalbank.lending.saga.platform.security.m2m;

import java.net.http.HttpClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Configures an isolated HTTP client used exclusively for fetching Machine-to-Machine (M2M) service tokens.
 *
 * <p><b>Security & Isolation:</b> Separates token request settings (such as connection and read timeouts)
 * from standard downstream business calls. This ensures token acquisition stays reliable and does not block
 * other HTTP operations during authentication with Keycloak.</p>
 */
@Configuration(proxyBeanMethods = false)
class SagaServiceTokenConfiguration {

    /**
     * Builds the dedicated {@link RestClient} bean used for M2M service token requests.
     *
     * @param builder The Spring {@link RestClient.Builder} instance.
     * @param properties Configuration properties containing custom connect and read timeouts.
     * @return A configured {@link RestClient} bean named {@code sagaServiceTokenRestClient}.
     */
    @Bean
    @Qualifier("sagaServiceTokenRestClient")
    RestClient sagaServiceTokenRestClient(
            RestClient.Builder builder,
            SagaServiceTokenProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.responseTimeout());
        return builder.requestFactory(requestFactory).build();
    }
}