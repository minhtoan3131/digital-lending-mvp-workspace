package com.digitalbank.lending.saga.disbursement.application.port.in;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ClaimDisbursementTransactionCommandTest {

    private static final Instant CLAIMED_AT = Instant.parse("2026-11-20T10:00:00Z");

    @Test
    void constructor_ShouldAcceptCommand_WhenAllValuesAreValid() {
        assertThatCode(() -> new ClaimDisbursementTransactionCommand(
                "worker-a", CLAIMED_AT, Duration.ofSeconds(15)))
                .doesNotThrowAnyException();
    }

    @Test
    void constructor_ShouldRejectCommand_WhenLeaseOwnerIsBlank() {
        assertThatThrownBy(() -> new ClaimDisbursementTransactionCommand(
                " ", CLAIMED_AT, Duration.ofSeconds(15)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void constructor_ShouldRejectCommand_WhenLeaseOwnerIsTooLong() {
        assertThatThrownBy(() -> new ClaimDisbursementTransactionCommand(
                "w".repeat(129), CLAIMED_AT, Duration.ofSeconds(15)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void constructor_ShouldRejectCommand_WhenClaimedAtIsNull() {
        assertThatThrownBy(() -> new ClaimDisbursementTransactionCommand(
                "worker-a", null, Duration.ofSeconds(15)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("claimedAt must not be null");
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void constructor_ShouldRejectCommand_WhenLeaseDurationIsNotPositive(long seconds) {
        assertThatThrownBy(() -> new ClaimDisbursementTransactionCommand(
                "worker-a", CLAIMED_AT, Duration.ofSeconds(seconds)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("leaseDuration must be positive");
    }
}
