package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.bff.platform.runtime.BffRuntimeProperties;
import java.time.Duration;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/** Protects property binding and the query client's separate bean identity. */
class SagaLoanApplicationQueryConfigurationTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(SagaLoanApplicationQueryProperties.class)
    static class PropertyConfiguration {
    }

    @Test
    void configuration_ShouldBindIndependentTimeouts_WhenQueryClientIsCreated() {
        new ApplicationContextRunner()
                .withUserConfiguration(PropertyConfiguration.class,
                        SagaLoanApplicationQueryConfiguration.class)
                .withBean(RestClient.Builder.class, RestClient::builder)
                .withBean(BffRuntimeProperties.class, () -> new BffRuntimeProperties(
                        null, null, new BffRuntimeProperties.Downstream(
                        "http://127.0.0.1:8081", "http://127.0.0.1:8082")))
                .withPropertyValues(
                        "digital-lending.bff.saga-loan-application-query.connect-timeout=700ms",
                        "digital-lending.bff.saga-loan-application-query.read-timeout=900ms")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var properties = context.getBean(SagaLoanApplicationQueryProperties.class);
                    assertThat(properties.connectTimeout()).isEqualTo(Duration.ofMillis(700));
                    assertThat(properties.readTimeout()).isEqualTo(Duration.ofMillis(900));
                    assertThat(context).hasBean("sagaLoanApplicationQueryHttpClient");
                    assertThat(context).hasBean("sagaLoanApplicationQueryRestClient");
                    assertThat(context).doesNotHaveBean("sagaSubmissionRestClient");
                });
    }

    @Test
    void properties_ShouldUseDefaults_WhenNoTimeoutsAreProvided() {
        var properties = new SagaLoanApplicationQueryProperties(null, null);
        assertThat(properties.connectTimeout()).isEqualTo(Duration.ofSeconds(2));
        assertThat(properties.readTimeout()).isEqualTo(Duration.ofSeconds(2));
    }

    @ParameterizedTest
    @MethodSource("invalidDurations")
    void properties_ShouldRejectUnsafeTimeouts_WhenValuesAreInvalid(Duration value) {
        assertThatThrownBy(() -> new SagaLoanApplicationQueryProperties(
                value, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SagaLoanApplicationQueryProperties(
                Duration.ofSeconds(1), value))
                .isInstanceOf(IllegalArgumentException.class);
    }

    static Stream<Duration> invalidDurations() {
        return Stream.of(Duration.ZERO, Duration.ofMillis(-1), Duration.ofNanos(1));
    }
}
