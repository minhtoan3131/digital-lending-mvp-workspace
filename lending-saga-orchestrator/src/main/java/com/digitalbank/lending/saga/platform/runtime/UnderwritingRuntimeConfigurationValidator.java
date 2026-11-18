package com.digitalbank.lending.saga.platform.runtime;

import com.digitalbank.lending.saga.platform.security.m2m.SagaServiceTokenProperties;
import com.digitalbank.lending.saga.underwriting.adapter.in.worker.UnderwritingWorkerProperties;
import com.digitalbank.lending.saga.underwriting.adapter.out.simulator.UnderwritingProviderProperties;
import java.time.Duration;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Checks that token, provider and worker timing values are safe together. Each value is
 * already checked by itself.
 */
@Component
final class UnderwritingRuntimeConfigurationValidator implements ApplicationRunner {

    private final SagaRuntimeProperties runtimeProperties;
    private final SagaServiceTokenProperties tokenProperties;
    private final UnderwritingProviderProperties providerProperties;
    private final UnderwritingWorkerProperties workerProperties;

    UnderwritingRuntimeConfigurationValidator(
            SagaRuntimeProperties runtimeProperties,
            SagaServiceTokenProperties tokenProperties,
            UnderwritingProviderProperties providerProperties,
            UnderwritingWorkerProperties workerProperties) {
        this.runtimeProperties = runtimeProperties;
        this.tokenProperties = tokenProperties;
        this.providerProperties = providerProperties;
        this.workerProperties = workerProperties;
    }

    /**
     * Fails startup when the total network time can be longer than the worker lease.
     */
    @Override
    public void run(ApplicationArguments args) {
        validate();
    }

    void validate() {
        runtimeProperties.validate();
        tokenProperties.validate();
        providerProperties.validate();

        Duration tokenBudget = tokenProperties.connectTimeout()
                .plus(tokenProperties.responseTimeout());
        Duration restBudget = providerProperties.restConnectTimeout()
                .plus(providerProperties.restResponseTimeout());
        Duration providerBudget = max(restBudget, providerProperties.grpcDeadline());
        Duration minimumSafeLease = tokenBudget
                .plus(providerBudget)
                .plus(workerProperties.leaseSafetyMargin());

        if (workerProperties.leaseDuration().compareTo(minimumSafeLease) <= 0) {
            throw new IllegalStateException(
                    "underwriting-worker.lease-duration must be greater than "
                            + "token budget + max provider budget + lease-safety-margin");
        }
    }

    private static Duration max(Duration first, Duration second) {
        return first.compareTo(second) >= 0 ? first : second;
    }
}

