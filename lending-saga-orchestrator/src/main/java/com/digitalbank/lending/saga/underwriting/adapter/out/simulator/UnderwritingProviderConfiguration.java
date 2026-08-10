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
 * Sets up network connections used to call underwriting provider services.
 *
 * <p>This class creates two separate clients:
 * <ul>
 *   <li><b>REST Client:</b> Used for HTTP calls to AML, CIC, and eKYC services.</li>
 *   <li><b>gRPC Channel:</b> Used for fast binary calls to the Rule Engine service.</li>
 * </ul>
 *
 * <p><b>Why this is important:</b> Setting custom timeouts and addresses keeps network
 * calls safe and prevents the application from waiting too long when a service is slow.</p>
 */
@Configuration(proxyBeanMethods = false)
class UnderwritingProviderConfiguration {

    /**
     * Creates a dedicated REST client for HTTP calls to external provider simulators.
     *
     * @param builder The Spring RestClient builder.
     * @param runtimeProperties Contains the base URL for the simulator.
     * @param providerProperties Contains connection and read timeout values.
     * @return A configured {@link RestClient} named {@code underwritingSimulatorRestClient}.
     */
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
     * Creates a gRPC channel for sending facts to the Rule Engine service.
     *
     * <p>This channel closes automatically when the application stops.</p>
     *
     * @param runtimeProperties Contains the gRPC host, port, and plaintext mode setting.
     * @return A configured {@link ManagedChannel} named {@code underwritingRuleChannel}.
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