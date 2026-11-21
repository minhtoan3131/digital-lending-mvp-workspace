package com.digitalbank.lending.saga.loanapplication.api;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Protects the persistence command before it reaches the database adapter.
 */
class FailDisbursementCommandTest {

    private static final UUID APPLICATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final Instant FAILED_AT = Instant.parse("2026-11-17T10:03:00Z");

    @Test
    void constructor_ShouldAcceptCommand_WhenAllValuesAreValid() {
        assertThatCode(() -> new FailDisbursementCommand(APPLICATION_ID, 0, FAILED_AT))
                .doesNotThrowAnyException();
    }

    @Test
    void constructor_ShouldRejectCommand_WhenApplicationIdIsNull() {
        assertThatThrownBy(() -> new FailDisbursementCommand(null, 0, FAILED_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("loanApplicationId must not be null");
    }

    @Test
    void constructor_ShouldRejectCommand_WhenExpectedVersionIsNegative() {
        assertThatThrownBy(() -> new FailDisbursementCommand(APPLICATION_ID, -1, FAILED_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("expectedVersion must not be negative");
    }

    @Test
    void constructor_ShouldRejectCommand_WhenFailedAtIsNull() {
        assertThatThrownBy(() -> new FailDisbursementCommand(APPLICATION_ID, 0, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("failedAt must not be null");
    }
}
