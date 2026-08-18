package com.digitalbank.lending.saga.platform.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.underwriting.adapter.in.worker.UnderwritingWorkerProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/**
 * Verifies that the test runtime loads safe and deterministic Saga settings.
 */
class SagaRuntimeConfigurationIT extends AbstractSagaSpringBootIT {

    @Autowired
    private Environment environment;

    @Autowired
    private SagaRuntimeProperties runtimeProperties;

    @Autowired
    private UnderwritingWorkerProperties workerProperties;

    @Test
    void testProfile_ShouldLoadSafeUnderwritingRuntimeConfiguration() {
        assertThat(environment.acceptsProfiles(Profiles.of("test"))).isTrue();
        assertThat(workerProperties.enabled()).isFalse();
        assertThat(workerProperties.leaseDuration()).isEqualTo(Duration.ofSeconds(15));
        assertThat(workerProperties.leaseSafetyMargin()).isEqualTo(Duration.ofSeconds(1));
        assertThat(runtimeProperties.downstream().simulatorGrpcPlaintext()).isTrue();
    }
}
