package com.digitalbank.lending.saga.disbursement.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Protects when automatic work on a ticket expires. The deadline counts from the ticket creation.
 */
class OperatorReviewDeadlineTest {

    private static final Instant CREATED_AT = Instant.parse("2026-11-20T10:00:00Z");
    private static final OperatorReviewDeadline DEADLINE =
            new OperatorReviewDeadline(Duration.ofMinutes(30));

    @Test
    void hasPassed_ShouldBeFalse_BeforeTheDeadline() {
        Instant justBefore = CREATED_AT.plus(Duration.ofMinutes(30)).minusMillis(1);

        assertThat(DEADLINE.hasPassed(ticket(), justBefore)).isFalse();
    }

    @Test
    void hasPassed_ShouldBeTrue_AtAndAfterTheDeadline() {
        assertThat(DEADLINE.hasPassed(ticket(), CREATED_AT.plus(Duration.ofMinutes(30)))).isTrue();
        assertThat(DEADLINE.hasPassed(ticket(), CREATED_AT.plus(Duration.ofDays(1)))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT0S", "-PT1S"})
    void constructor_ShouldRejectValue_WhenItIsNotPositive(String value) {
        assertThatThrownBy(() -> new OperatorReviewDeadline(Duration.parse(value)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("value must be positive");
    }

    @Test
    void constructor_ShouldRejectValue_WhenItIsMissing() {
        assertThatThrownBy(() -> new OperatorReviewDeadline(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("value must be positive");
    }

    private static DisbursementTransaction ticket() {
        return DisbursementTransaction.initial(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                CREATED_AT);
    }
}
