package com.digitalbank.lending.saga.platform.runtime;

import com.digitalbank.lending.saga.platform.security.m2m.SagaServiceTokenProperties;
import com.digitalbank.lending.saga.underwriting.adapter.in.worker.UnderwritingWorkerProperties;
import com.digitalbank.lending.saga.underwriting.adapter.out.simulator.UnderwritingProviderProperties;
import java.time.Duration;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Validates safety relations across underwriting runtime property groups.
 *
 * <p>Local validation checks whether one value is valid by itself. This
 * validator checks whether token, provider, and worker timing values are safe
 * when used together.</p>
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
     * Fails application startup when the combined network budget can outlive
     * the configured worker lease.
     *
     * @param args application startup arguments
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

