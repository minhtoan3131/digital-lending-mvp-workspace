package com.digitalbank.lending.bff.dashboard.adapter.out;

import com.digitalbank.lending.bff.platform.runtime.BffRuntimeProperties;
import java.net.http.HttpClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Creates the REST client for the Dashboard adapters, with the Simulator URL and the Dashboard
 * timeouts.
 */
@Configuration
public class DashboardProviderConfiguration {

    @Bean
    @Qualifier("dashboardSimulatorRestClient")
    RestClient dashboardSimulatorRestClient(
            RestClient.Builder builder,
            BffRuntimeProperties runtimeProperties,
            DashboardProviderProperties providerProperties
    ) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(providerProperties.connectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(providerProperties.readTimeout());

        return builder.clone()
                .baseUrl(runtimeProperties.downstream().simulatorBaseUrl())
                .requestFactory(requestFactory)
                .build();
    }
}
