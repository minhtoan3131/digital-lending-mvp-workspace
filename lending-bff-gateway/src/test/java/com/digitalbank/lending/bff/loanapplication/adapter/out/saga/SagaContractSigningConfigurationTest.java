package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationService;
import com.digitalbank.lending.bff.loanapplication.application.GetLoanApplicationUseCase;
import com.digitalbank.lending.bff.loanapplication.application.LoadLoanApplicationPort;
import com.digitalbank.lending.bff.loanapplication.application.SignLoanContractPort;
import com.digitalbank.lending.bff.loanapplication.application.SignLoanContractService;
import com.digitalbank.lending.bff.loanapplication.application.SignLoanContractUseCase;
import com.digitalbank.lending.bff.platform.runtime.BffRuntimeProperties;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceToken;
import com.digitalbank.lending.bff.platform.security.m2m.ServiceTokenProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/** Checks both operation configurations and their qualified adapter dependencies. */
class SagaContractSigningConfigurationTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties({
            SagaLoanApplicationQueryProperties.class,
            SagaContractSigningProperties.class
    })
    static class PropertyConfiguration {
    }

    @Test
    void configuration_ShouldWireSeparateOperations_WhenBothClientsArePresent() {
        new ApplicationContextRunner()
                .withUserConfiguration(
                        PropertyConfiguration.class,
                        SagaLoanApplicationQueryConfiguration.class,
                        SagaContractSigningConfiguration.class,
                        SagaLoanApplicationResponseReader.class,
                        SagaLoanApplicationQueryAdapter.class,
                        SagaContractSigningAdapter.class,
                        GetLoanApplicationService.class,
                        SignLoanContractService.class)
                .withBean(RestClient.Builder.class, RestClient::builder)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(BffRuntimeProperties.class, () -> new BffRuntimeProperties(
                        null, null, new BffRuntimeProperties.Downstream(
                        "http://127.0.0.1:8081", "http://127.0.0.1:8082")))
                .withBean(ServiceTokenProvider.class, () -> target -> new ServiceToken(
                        "bff-service-token", "Bearer", Instant.parse("2099-01-01T00:00:00Z")))
                .withPropertyValues(
                        "digital-lending.bff.saga-loan-application-query.read-timeout=700ms",
                        "digital-lending.bff.saga-contract-signing.connect-timeout=800ms",
                        "digital-lending.bff.saga-contract-signing.read-timeout=1200ms")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(LoadLoanApplicationPort.class);
                    assertThat(context).hasSingleBean(SignLoanContractPort.class);
                    assertThat(context).hasSingleBean(GetLoanApplicationUseCase.class);
                    assertThat(context).hasSingleBean(SignLoanContractUseCase.class);
                    assertThat(context.getBean("sagaLoanApplicationQueryRestClient"))
                            .isNotSameAs(context.getBean("sagaContractSigningRestClient"));
                    assertThat(context.getBean("sagaLoanApplicationQueryHttpClient"))
                            .isNotSameAs(context.getBean("sagaContractSigningHttpClient"));
                    var query = context.getBean(SagaLoanApplicationQueryProperties.class);
                    var sign = context.getBean(SagaContractSigningProperties.class);
                    assertThat(query.readTimeout()).isEqualTo(Duration.ofMillis(700));
                    assertThat(sign.connectTimeout()).isEqualTo(Duration.ofMillis(800));
                    assertThat(sign.readTimeout()).isEqualTo(Duration.ofMillis(1200));
                });
    }

    @Test
    void properties_ShouldUseSigningDefaults_WhenValuesAreAbsent() {
        var properties = new SagaContractSigningProperties(null, null);
        assertThat(properties.connectTimeout()).isEqualTo(Duration.ofSeconds(2));
        assertThat(properties.readTimeout()).isEqualTo(Duration.ofSeconds(5));
    }

    @ParameterizedTest
    @MethodSource("invalidDurations")
    void properties_ShouldRejectUnsafeSigningTimeouts_WhenValuesAreInvalid(Duration value) {
        assertThatThrownBy(() -> new SagaContractSigningProperties(value, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SagaContractSigningProperties(Duration.ofSeconds(1), value))
                .isInstanceOf(IllegalArgumentException.class);
    }

    static Stream<Duration> invalidDurations() {
        return Stream.of(Duration.ZERO, Duration.ofMillis(-1), Duration.ofNanos(1));
    }
}
