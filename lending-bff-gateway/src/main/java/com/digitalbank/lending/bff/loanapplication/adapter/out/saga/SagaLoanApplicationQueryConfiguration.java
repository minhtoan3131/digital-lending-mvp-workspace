package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import com.digitalbank.lending.bff.platform.runtime.BffRuntimeProperties;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Creates dedicated query clients without changing the existing submit client. */
@Configuration(proxyBeanMethods = false)
public class SagaLoanApplicationQueryConfiguration {

    /** Spring closes the underlying connection pool when this bean is destroyed. */
    @Bean(destroyMethod = "close")
    CloseableHttpClient sagaLoanApplicationQueryHttpClient(
            SagaLoanApplicationQueryProperties properties) {
        return SagaLoanApplicationHttpClientFactory.create(
                properties.connectTimeout(), properties.readTimeout());
    }

    @Bean
    RestClient sagaLoanApplicationQueryRestClient(
            RestClient.Builder builder,
            BffRuntimeProperties runtime,
            @Qualifier("sagaLoanApplicationQueryHttpClient") CloseableHttpClient httpClient) {
        return builder.clone()
                .baseUrl(runtime.downstream().sagaBaseUrl())
                .requestFactory(new HttpComponentsClientHttpRequestFactory(httpClient))
                .build();
    }
}
