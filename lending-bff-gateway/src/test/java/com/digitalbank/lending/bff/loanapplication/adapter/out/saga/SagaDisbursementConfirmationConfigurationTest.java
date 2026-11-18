package com.digitalbank.lending.bff.loanapplication.adapter.out.saga;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.bff.loanapplication.application.ConfirmDisbursementPort;
import com.digitalbank.lending.bff.loanapplication.application.ConfirmDisbursementService;
import com.digitalbank.lending.bff.loanapplication.application.ConfirmDisbursementUseCase;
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

/** Checks that the confirmation client, port and use case are wired and use their own limits. */
class SagaDisbursementConfirmationConfigurationTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(SagaDisbursementConfirmationProperties.class)
    static class PropertyConfiguration {
    }

    @Test
    void configuration_ShouldWireConfirmation_WhenDependenciesArePresent() {
        new ApplicationContextRunner()
                .withUserConfiguration(
                        PropertyConfiguration.class,
                        SagaDisbursementConfirmationConfiguration.class,
                        SagaLoanApplicationResponseReader.class,
                        SagaDisbursementConfirmationAdapter.class,
                        ConfirmDisbursementService.class)
                .withBean(RestClient.Builder.class, RestClient::builder)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(BffRuntimeProperties.class, () -> new BffRuntimeProperties(
                        null, null, new BffRuntimeProperties.Downstream(
                        "http://127.0.0.1:8081", "http://127.0.0.1:8082")))
                .withBean(ServiceTokenProvider.class, () -> target -> new ServiceToken(
                        "bff-service-token", "Bearer", Instant.parse("2099-01-01T00:00:00Z")))
                .withPropertyValues(
                        "digital-lending.bff.saga-disbursement-confirmation.connect-timeout=800ms",
                        "digital-lending.bff.saga-disbursement-confirmation.read-timeout=1200ms")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(ConfirmDisbursementPort.class);
                    assertThat(context).hasSingleBean(ConfirmDisbursementUseCase.class);
                    var properties = context.getBean(SagaDisbursementConfirmationProperties.class);
                    assertThat(properties.connectTimeout()).isEqualTo(Duration.ofMillis(800));
                    assertThat(properties.readTimeout()).isEqualTo(Duration.ofMillis(1200));
                });
    }

    @Test
    void properties_ShouldUseDefaults_WhenValuesAreAbsent() {
        var properties = new SagaDisbursementConfirmationProperties(null, null);

        assertThat(properties.connectTimeout()).isEqualTo(Duration.ofSeconds(2));
        assertThat(properties.readTimeout()).isEqualTo(Duration.ofSeconds(5));
    }

    @ParameterizedTest
    @MethodSource("invalidDurations")
    void properties_ShouldRejectUnsafeTimeouts_WhenValuesAreInvalid(Duration value) {
        assertThatThrownBy(() -> new SagaDisbursementConfirmationProperties(
                value, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SagaDisbursementConfirmationProperties(
                Duration.ofSeconds(1), value))
                .isInstanceOf(IllegalArgumentException.class);
    }

    static Stream<Duration> invalidDurations() {
        return Stream.of(Duration.ZERO, Duration.ofMillis(-1), Duration.ofNanos(1));
    }
}
