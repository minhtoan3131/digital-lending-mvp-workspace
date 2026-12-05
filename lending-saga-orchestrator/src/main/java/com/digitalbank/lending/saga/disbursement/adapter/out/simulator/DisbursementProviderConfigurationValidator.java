package com.digitalbank.lending.saga.disbursement.adapter.out.simulator;

import com.digitalbank.lending.saga.disbursement.adapter.in.worker.DisbursementWorkerProperties;
import com.digitalbank.lending.saga.platform.security.m2m.SagaServiceTokenProperties;
import java.time.Duration;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Checks that the lease covers the longest provider call. Fee collection and refund share
 * the same gRPC deadline. Each value is already checked by itself.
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
     * Fails startup when the lease does not cover the token, provider and save budgets.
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
        Duration feeCallBudget = providerProperties.grpcDeadline();
        Duration coreCallBudget = providerProperties.restConnectTimeout()
                .plus(providerProperties.restResponseTimeout());
        Duration longestCallBudget =
                feeCallBudget.compareTo(coreCallBudget) >= 0 ? feeCallBudget : coreCallBudget;
        Duration minimumSafeLease = tokenBudget
                .plus(longestCallBudget)
                .plus(workerProperties.leaseSafetyMargin());

        if (workerProperties.leaseDuration().compareTo(minimumSafeLease) <= 0) {
            throw new IllegalStateException(
                    "disbursement-worker.lease-duration must be greater than "
                            + "token budget + longest provider call + lease-safety-margin");
        }
    }
}
