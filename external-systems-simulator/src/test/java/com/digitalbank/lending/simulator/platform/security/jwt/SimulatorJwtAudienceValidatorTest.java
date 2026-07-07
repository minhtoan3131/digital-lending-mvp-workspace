package com.digitalbank.lending.simulator.platform.security.jwt;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;


class SimulatorJwtAudienceValidatorTest {

    private final SimulatorJwtAudienceValidator validator =
            new SimulatorJwtAudienceValidator("external-systems-simulator");

    @Test
    void validate_ShouldReturnSuccess_WhenAudienceContainsSimulatorAudience() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .audience(List.of("external-systems-simulator"))
                .build();

        var result = validator.validate(jwt);

        assertThat(result.hasErrors()).isFalse();
    }

    @Test
    void validate_ShouldReturnFailure_WhenAudienceDoesNotContainSimulatorAudience() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .audience(List.of("lending-bff-gateway"))
                .build();

        var result = validator.validate(jwt);

        assertThat(result.hasErrors()).isTrue();
    }
}
