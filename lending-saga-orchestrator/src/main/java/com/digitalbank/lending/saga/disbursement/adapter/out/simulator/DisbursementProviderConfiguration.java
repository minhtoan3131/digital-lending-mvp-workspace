package com.digitalbank.lending.saga.disbursement.adapter.out.simulator;

import com.digitalbank.lending.saga.disbursement.adapter.in.worker.DisbursementWorkerProperties;
import com.digitalbank.lending.saga.disbursement.domain.CoreStatusPollInterval;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementFee;
import com.digitalbank.lending.saga.disbursement.domain.OperatorReviewDeadline;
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
 * Creates the fee value, the core status poll interval, the gRPC channel for fee calls and the
 * REST client for core calls.
 */
@Configuration(proxyBeanMethods = false)
class DisbursementProviderConfiguration {

    /**
     * Startup fails when the amount is not positive or the currency is not VND.
     */
    @Bean
    DisbursementFee disbursementFee(DisbursementFeeProperties properties) {
        return new DisbursementFee(properties.amount(), properties.currency());
    }

    @Bean
    CoreStatusPollInterval coreStatusPollInterval(DisbursementWorkerProperties properties) {
        return new CoreStatusPollInterval(properties.coreStatusPollInterval());
    }

    @Bean
    OperatorReviewDeadline operatorReviewDeadline(DisbursementWorkerProperties properties) {
        return new OperatorReviewDeadline(properties.operatorReviewAfter());
    }

    /**
     * The channel closes when the application stops.
     */
    @Bean(destroyMethod = "shutdownNow")
    @Qualifier("disbursementFeeChannel")
    ManagedChannel disbursementFeeChannel(SagaRuntimeProperties runtimeProperties) {
        SagaRuntimeProperties.Downstream downstream = runtimeProperties.downstream();
        ManagedChannelBuilder<?> builder = ManagedChannelBuilder.forAddress(
                downstream.simulatorGrpcHost(),
                downstream.simulatorGrpcPort());
        if (downstream.simulatorGrpcPlaintext()) {
            builder.usePlaintext();
        }
        return builder.build();
    }

    @Bean
    @Qualifier("disbursementSimulatorRestClient")
    RestClient disbursementSimulatorRestClient(
            RestClient.Builder builder,
            SagaRuntimeProperties runtimeProperties,
            DisbursementProviderProperties providerProperties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(providerProperties.restConnectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(providerProperties.restResponseTimeout());

        return builder
                .baseUrl(runtimeProperties.downstream().simulatorBaseUrl())
                .requestFactory(requestFactory)
                .build();
    }
}
