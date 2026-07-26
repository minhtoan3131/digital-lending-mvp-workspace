package com.digitalbank.lending.bff.document.adapter.out.dms;

import com.digitalbank.lending.bff.platform.runtime.BffRuntimeProperties;

import java.net.http.HttpClient;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Creates the dedicated HTTP client used for DMS document uploads.
 *
 * <p>The client uses the Simulator base URL with upload-specific connection
 * and response timeouts. It is separate from clients used for small Dashboard
 * requests.</p>
 */
@Configuration(proxyBeanMethods = false)
public class DocumentProviderConfiguration {

    /**
     * Creates the REST client used only by the DMS upload adapter.
     *
     * @param builder shared REST client builder
     * @param runtimeProperties runtime endpoints for the BFF
     * @param providerProperties DMS upload timeout settings
     * @return DMS REST client with explicit connection and read timeouts
     */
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