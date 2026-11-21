package com.digitalbank.lending.saga.disbursement.adapter.out.simulator;

import com.digitalbank.lending.saga.disbursement.adapter.in.worker.DisbursementWorkerProperties;
import com.digitalbank.lending.saga.platform.security.m2m.SagaServiceTokenProperties;
import java.time.Duration;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Checks that the lease is long enough for one fee call. Each value is already checked by itself.
 */
@Component
final class DisbursementProviderConfigurationValidator implements ApplicationRunner {

    private final DisbursementWorkerProperties workerProperties;
    private final DisbursementProviderProperties providerProperties;
    private final SagaServiceTokenProperties tokenProperties;

    DisbursementProviderConfigurationValidator(
            DisbursementWorkerProperties workerProperties,
            DisbursementProviderProperties providerProperties,
            SagaServiceTokenProperties tokenProperties) {
        this.workerProperties = workerProperties;
        this.providerProperties = providerProperties;
        this.tokenProperties = tokenProperties;
    }

    /**
     * Fails startup when the lease can end before a fee call ends.
     */
    @Override
    public void run(ApplicationArguments args) {
        validate();
    }

    void validate() {
        // Token timeouts must be valid before they are added.
        tokenProperties.validate();

        Duration tokenBudget = tokenProperties.connectTimeout()
                .plus(tokenProperties.responseTimeout());
        Duration minimumSafeLease = tokenBudget
                .plus(providerProperties.grpcDeadline())
                .plus(workerProperties.leaseSafetyMargin());

        if (workerProperties.leaseDuration().compareTo(minimumSafeLease) <= 0) {
            throw new IllegalStateException(
                    "disbursement-worker.lease-duration must be greater than "
                            + "token budget + fee call deadline + lease-safety-margin");
        }
    }
}
