package com.digitalbank.lending.saga.underwriting.adapter.out.simulator;

import com.digitalbank.lending.saga.platform.runtime.SagaRuntimeProperties;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import java.net.http.HttpClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Creates the clients for provider calls: a REST client for AML, CIC and eKYC, and a gRPC
 * channel for the Rule Engine. Custom timeouts keep the app from waiting too long on a slow
 * service.
 */
@Configuration(proxyBeanMethods = false)
class UnderwritingProviderConfiguration {

    @Bean
    @Qualifier("underwritingSimulatorRestClient")
    RestClient underwritingSimulatorRestClient(
            RestClient.Builder builder,
            SagaRuntimeProperties runtimeProperties,
            UnderwritingProviderProperties providerProperties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(providerProperties.restConnectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(providerProperties.restResponseTimeout());

        return builder
                .baseUrl(runtimeProperties.downstream().simulatorBaseUrl())
                .requestFactory(requestFactory)
                .build();
    }

    /**
     * The channel closes when the application stops.
     */
    @Bean(destroyMethod = "shutdownNow")
    @Qualifier("underwritingRuleChannel")
    ManagedChannel underwritingRuleChannel(SagaRuntimeProperties runtimeProperties) {
        SagaRuntimeProperties.Downstream downstream = runtimeProperties.downstream();
        ManagedChannelBuilder<?> builder = ManagedChannelBuilder.forAddress(
                downstream.simulatorGrpcHost(),
                downstream.simulatorGrpcPort());
        if (downstream.simulatorGrpcPlaintext()) {
            builder.usePlaintext();
        }
        return builder.build();
    }
}