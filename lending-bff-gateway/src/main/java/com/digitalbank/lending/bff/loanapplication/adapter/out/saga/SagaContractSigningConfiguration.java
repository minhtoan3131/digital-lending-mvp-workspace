package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import com.digitalbank.lending.bff.platform.runtime.BffRuntimeProperties;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Creates a separate single-attempt signing client with its own timeouts. */
@Configuration(proxyBeanMethods = false)
public class SagaContractSigningConfiguration {

    @Bean(destroyMethod = "close")
    CloseableHttpClient sagaContractSigningHttpClient(SagaContractSigningProperties properties) {
        return SagaLoanApplicationHttpClientFactory.create(
                properties.connectTimeout(), properties.readTimeout());
    }

    @Bean
    RestClient sagaContractSigningRestClient(
            RestClient.Builder builder,
            BffRuntimeProperties runtime,
            @Qualifier("sagaContractSigningHttpClient") CloseableHttpClient httpClient) {
        return builder.clone()
                .baseUrl(runtime.downstream().sagaBaseUrl())
                .requestFactory(new HttpComponentsClientHttpRequestFactory(httpClient))
                .build();
    }
}
