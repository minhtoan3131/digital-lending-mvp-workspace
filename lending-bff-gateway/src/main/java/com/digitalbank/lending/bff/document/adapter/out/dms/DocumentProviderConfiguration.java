package com.digitalbank.lending.bff.document.adapter.out.dms;

import com.digitalbank.lending.bff.platform.runtime.BffRuntimeProperties;

import java.net.http.HttpClient;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Creates the HTTP infrastructure used by the DMS upload adapter.
 */
@Configuration(proxyBeanMethods = false)
public class DocumentProviderConfiguration {

    @Bean
    @Qualifier("documentDmsRestClient")
    RestClient documentDmsRestClient(
            RestClient.Builder builder,
            BffRuntimeProperties runtimeProperties,
            DocumentProviderProperties providerProperties) {

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(providerProperties.connectTimeout())
                .build();

        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(httpClient);

        requestFactory.setReadTimeout(providerProperties.readTimeout());

        return builder.clone()
                .baseUrl(runtimeProperties.downstream().simulatorBaseUrl())
                .requestFactory(requestFactory)
                .build();
    }
}