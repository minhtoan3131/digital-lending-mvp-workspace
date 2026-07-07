package com.digitalbank.lending.simulator.platform.security;

import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "digital-lending.simulator.security")
public record SimulatorSecurityProperties(
        String issuerUri,
        String audience,
        String trustedBffClientId,
        String trustedSagaClientId
) {

    public SimulatorSecurityProperties {
        requireText(issuerUri, "issuerUri must not be blank");
        requireText(audience, "audience must not be blank");
        requireText(trustedBffClientId, "trustedBffClientId must not be blank");
        requireText(trustedSagaClientId, "trustedSagaClientId must not be blank");
    }

    public Set<String> trustedClientIds() {
        return Set.of(trustedBffClientId, trustedSagaClientId);
    }

    public Set<String> supportedScopes() {
        return Set.of(
                "simulator.crm.read",
                "simulator.core.balance.read",
                "simulator.dms.write",
                "simulator.aml.invoke",
                "simulator.cic.invoke",
                "simulator.ekyc.invoke",
                "simulator.rule.invoke",
                "simulator.fee.invoke",
                "simulator.core.disburse",
                "simulator.core.status.read"
        );
    }

    private static void requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
    }
}
