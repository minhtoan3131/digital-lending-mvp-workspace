package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import com.digitalbank.lending.bff.platform.runtime.BffRuntimeProperties;
import java.net.http.HttpClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Creates the HTTP client used for Saga application submission calls.
 *
 * <p>The client has dedicated timeouts and the Saga base URL. It does not
 * install an automatic retry interceptor because the outcome of a timed-out
 * POST may already be committed in Saga.</p>
 */
@Configuration(proxyBeanMethods = false)
public class SagaSubmissionConfiguration {

    @Bean
    @Qualifier("sagaSubmissionRestClient")
    RestClient sagaSubmissionRestClient(
            RestClient.Builder builder,
            BffRuntimeProperties runtimeProperties,
            SagaSubmissionProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .build();

        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.readTimeout());

        return builder.clone()
                .baseUrl(runtimeProperties.downstream().sagaBaseUrl())
                .requestFactory(requestFactory)
                .build();
    }
}

