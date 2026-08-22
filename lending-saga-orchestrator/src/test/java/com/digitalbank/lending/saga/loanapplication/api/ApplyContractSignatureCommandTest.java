package com.digitalbank.lending.saga.loanapplication.api;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Protects the persistence command before it reaches the database adapter.
 */
class ApplyContractSignatureCommandTest {

    private static final UUID APPLICATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final Instant SIGNED_AT =
            Instant.parse("2026-08-21T03:00:01Z");

    @Test
    void constructor_ShouldAcceptCommand_WhenAllGuardValuesAreValid() {
        assertThatCode(() -> command(0, "1.0"))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "v1.0", "1.0.0", "12345678.12345678"})
    void constructor_ShouldRejectCommand_WhenContractVersionIsInvalid(
            String contractVersion) {
        assertThatThrownBy(() -> command(0, contractVersion))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void constructor_ShouldRejectCommand_WhenExpectedVersionIsNegative() {
        assertThatThrownBy(() -> command(-1, "1.0"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("expectedVersion must not be negative");
    }

    @Test
    void constructor_ShouldRejectCommand_WhenTrustedOwnerIsInvalid() {
        assertThatThrownBy(() -> new ApplyContractSignatureCommand(
                APPLICATION_ID,
                "customer-user-001",
                "invalid-cif",
                0,
                "1.0",
                SIGNED_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("cifCode has an invalid format");
    }

    private static ApplyContractSignatureCommand command(
            long expectedVersion,
            String contractVersion) {
        return new ApplyContractSignatureCommand(
                APPLICATION_ID,
                "customer-user-001",
                "CIF000001",
                expectedVersion,
                contractVersion,
                SIGNED_AT
        );
    }
}
