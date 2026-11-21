package com.digitalbank.lending.saga.disbursement.adapter.out.simulator;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.disbursement.adapter.in.worker.DisbursementWorkerProperties;
import com.digitalbank.lending.saga.platform.security.m2m.SagaServiceTokenProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/**
 * Protects the rule that the lease must be longer than one fee call. With a token budget of 2.5
 * seconds, a fee deadline of 2 seconds and a margin of 1 second, the minimum is 5.5 seconds.
 */
class DisbursementProviderConfigurationValidatorTest {

    @Test
    void validate_ShouldAcceptConfiguration_WhenLeaseIsLongEnough() {
        DisbursementProviderConfigurationValidator validator =
                validator(Duration.ofSeconds(15), Duration.ofSeconds(2));

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    void validate_ShouldAcceptConfiguration_WhenLeaseIsJustAboveMinimum() {
        DisbursementProviderConfigurationValidator validator =
                validator(Duration.ofMillis(5_501), Duration.ofSeconds(2));

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    void validate_ShouldRejectConfiguration_WhenLeaseEqualsMinimum() {
        DisbursementProviderConfigurationValidator validator =
                validator(Duration.ofMillis(5_500), Duration.ofSeconds(2));

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("lease-duration");
    }

    @Test
    void validate_ShouldRejectConfiguration_WhenFeeDeadlineIsLongerThanLease() {
        DisbursementProviderConfigurationValidator validator =
                validator(Duration.ofSeconds(15), Duration.ofSeconds(30));

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("lease-duration");
    }

    private static DisbursementProviderConfigurationValidator validator(
            Duration leaseDuration,
            Duration feeDeadline) {
        return new DisbursementProviderConfigurationValidator(
                new DisbursementWorkerProperties(
                        true,
                        "configuration-test-worker",
                        Duration.ofMillis(500),
                        10,
                        leaseDuration,
                        Duration.ofSeconds(1)),
                new DisbursementProviderProperties(feeDeadline),
                tokenProperties());
    }

    private static SagaServiceTokenProperties tokenProperties() {
        return new SagaServiceTokenProperties(
                Duration.ofMillis(500),
                Duration.ofSeconds(2),
                30,
                new SagaServiceTokenProperties.Scopes(
                        "simulator.aml.invoke",
                        "simulator.cic.invoke",
                        "simulator.ekyc.invoke",
                        "simulator.rule.invoke",
                        "simulator.fee.invoke"));
    }
}
