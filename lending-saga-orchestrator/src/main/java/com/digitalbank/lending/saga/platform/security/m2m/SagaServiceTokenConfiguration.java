package com.digitalbank.lending.saga.platform.security.m2m;

import java.net.http.HttpClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Creates a separate HTTP client only for service token requests.
 *
 * <p>Token timeouts stay apart from business calls, so token requests do not block other HTTP
 * calls.</p>
 */
@Configuration(proxyBeanMethods = false)
class SagaServiceTokenConfiguration {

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