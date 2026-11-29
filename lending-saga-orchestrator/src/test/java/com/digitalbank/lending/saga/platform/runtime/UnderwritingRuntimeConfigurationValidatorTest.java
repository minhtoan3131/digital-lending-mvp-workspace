package com.digitalbank.lending.saga.platform.runtime;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.platform.security.m2m.SagaServiceTokenProperties;
import com.digitalbank.lending.saga.underwriting.adapter.in.worker.UnderwritingWorkerProperties;
import com.digitalbank.lending.saga.underwriting.adapter.out.simulator.UnderwritingProviderProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/**
 * Unit tests verifying cross-property timing safety invariants and upper bounds
 * across token, provider, and worker configuration groups.
 */
class UnderwritingRuntimeConfigurationValidatorTest {

    /**
     * Verifies that validation succeeds when the worker lease duration strictly exceeds
     * the combined worst-case network budget plus the lease safety margin.
     */
    @Test
    void validate_ShouldAcceptConfiguration_WhenLeaseExceedsWorstCaseBudget() {
        UnderwritingRuntimeConfigurationValidator validator = validator(
                Duration.ofSeconds(15),
                Duration.ofSeconds(1));

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    /**
     * Verifies that validation fails when the worker lease duration exactly equals
     * the minimum safe lease budget (token budget 2.5s + REST budget 2.5s + margin 1s = 6s).
     * Strict inequality is required to reserve time for guarded database transitions.
     */
    @Test
    void validate_ShouldRejectConfiguration_WhenLeaseEqualsMinimumSafeBudget() {
        // 500ms + 2s token, 500ms + 2s REST, and 1s margin = 6s.
        UnderwritingRuntimeConfigurationValidator validator = validator(
                Duration.ofSeconds(6),
                Duration.ofSeconds(1));

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("lease-duration");
    }

    /**
     * Verifies that local validation in provider properties rejects timeout values
     * exceeding the maximum allowable network timeout of 30 seconds.
     */
    @Test
    void providerProperties_ShouldRejectTimeout_WhenUpperBoundIsExceeded() {
        UnderwritingProviderProperties properties = new UnderwritingProviderProperties(
                Duration.ofSeconds(31),
                Duration.ofSeconds(2),
                Duration.ofSeconds(2));

        assertThatThrownBy(properties::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("rest-connect-timeout");
    }

    /**
     * Verifies that local validation in token properties rejects refresh skew durations
     * exceeding the maximum allowable window of 300 seconds.
     */
    @Test
    void tokenProperties_ShouldRejectRefreshSkew_WhenUpperBoundIsExceeded() {
        SagaServiceTokenProperties properties = tokenProperties(301);

        assertThatThrownBy(properties::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("refresh-skew-seconds");
    }

    /**
     * Verifies that local validation in worker properties rejects batch sizes
     * exceeding the operational ceiling of 100 items.
     */
    @Test
    void workerProperties_ShouldRejectBatchSize_WhenUpperBoundIsExceeded() {
        assertThatThrownBy(() -> workerProperties(
                Duration.ofSeconds(15),
                Duration.ofSeconds(1),
                101))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("batch-size");
    }

    /**
     * Constructs a fully populated {@link UnderwritingRuntimeConfigurationValidator}
     * with valid baseline dependencies and customizable worker lease timing settings.
     *
     * @param leaseDuration the worker lease duration to evaluate
     * @param safetyMargin the reserved lease safety margin for database transitions
     * @return a configured validator instance ready for validation execution
     */
    private static UnderwritingRuntimeConfigurationValidator validator(
            Duration leaseDuration,
            Duration safetyMargin) {
        return new UnderwritingRuntimeConfigurationValidator(
                SagaRuntimePropertiesTest.validProperties(
                        "http://127.0.0.1:8082",
                        "127.0.0.1",
                        9092),
                tokenProperties(30),
                new UnderwritingProviderProperties(
                        Duration.ofMillis(500),
                        Duration.ofSeconds(2),
                        Duration.ofSeconds(2)),
                workerProperties(leaseDuration, safetyMargin, 10));
    }

    /**
     * Constructs a valid {@link SagaServiceTokenProperties} instance with standard timeouts,
     * exact provider scopes, and a customizable refresh skew window.
     *
     * @param refreshSkewSeconds the cache refresh skew duration in seconds
     * @return a populated {@link SagaServiceTokenProperties} instance
     */
    private static SagaServiceTokenProperties tokenProperties(long refreshSkewSeconds) {
        return new SagaServiceTokenProperties(
                Duration.ofMillis(500),
                Duration.ofSeconds(2),
                refreshSkewSeconds,
                new SagaServiceTokenProperties.Scopes(
                        "simulator.aml.invoke",
                        "simulator.cic.invoke",
                        "simulator.ekyc.invoke",
                        "simulator.rule.invoke",
                        "simulator.fee.invoke",
                        "simulator.core.disburse",
                        "simulator.core.status.read"));
    }

    /**
     * Constructs a valid {@link UnderwritingWorkerProperties} instance with customizable
     * lease timing, safety margin, and batch processing limits.
     *
     * @param leaseDuration the ownership lease duration for claimed execution steps
     * @param safetyMargin the time reserved for guarded database transition commits
     * @param batchSize the maximum number of items processed in one polling cycle
     * @return a populated {@link UnderwritingWorkerProperties} instance
     */
    private static UnderwritingWorkerProperties workerProperties(
            Duration leaseDuration,
            Duration safetyMargin,
            int batchSize) {
        return new UnderwritingWorkerProperties(
                true,
                "configuration-test-worker",
                Duration.ofMillis(500),
                batchSize,
                leaseDuration,
                safetyMargin,
                3);
    }
}

