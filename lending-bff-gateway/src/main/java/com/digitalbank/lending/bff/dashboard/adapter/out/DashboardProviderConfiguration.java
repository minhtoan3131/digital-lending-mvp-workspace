package com.digitalbank.lending.bff.dashboard.adapter.out;

import com.digitalbank.lending.bff.platform.runtime.BffRuntimeProperties;
import java.net.http.HttpClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Creates HTTP infrastructure used only by Dashboard provider adapters.
 *
 * <p>The configured client uses the Simulator base URL and the Dashboard
 * connect and read timeouts.
 */
@Configuration
public class DashboardProviderConfiguration {

    /**
     * Creates the REST client used by CRM and Core Balance adapters.
     *
     * @param builder the shared Spring REST client builder
     * @param runtimeProperties the BFF downstream service settings
     * @param providerProperties the Dashboard provider timeout settings
     * @return the REST client configured for Simulator
     */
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
