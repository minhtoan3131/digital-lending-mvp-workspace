package com.digitalbank.lending.saga.underwriting.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Protects execution transitions independently from JPA and worker scheduling.
 * Tests pure domain state machine behavior in memory.
 */
class UnderwritingExecutionTest {

    private static final Instant NOW = Instant.parse("2026-08-06T00:00:00Z");

    @Test
    void claim_ShouldCreateLeaseAndIncrementAttempt_WhenExecutionIsReady() {
        UnderwritingExecution claimed = initial().claim(
                "worker-a",
                NOW,
                Duration.ofSeconds(15),
                3);

        assertThat(claimed.executionStatus())
                .isEqualTo(UnderwritingExecutionStatus.PROCESSING);
        assertThat(claimed.currentStep()).isEqualTo(UnderwritingStep.AML);
        assertThat(claimed.leaseOwner()).isEqualTo("worker-a");
        assertThat(claimed.leaseUntil()).isEqualTo(NOW.plusSeconds(15));
        assertThat(claimed.attemptCount()).isEqualTo(1);
    }

    @Test
    void checkpoint_ShouldMoveToNextStepAndReleaseLease_WhenClaimIsCurrent() {
        UnderwritingExecution claimed = initial().claim(
                "worker-a",
                NOW,
                Duration.ofSeconds(15),
                3);

        UnderwritingExecution checkpointed = claimed.checkpoint(
                claimed.version(),
                UnderwritingStep.AML,
                "worker-a",
                "AML_CLEAR",
                NOW.plusSeconds(1));

        assertThat(checkpointed.executionStatus())
                .isEqualTo(UnderwritingExecutionStatus.READY);
        assertThat(checkpointed.currentStep()).isEqualTo(UnderwritingStep.CIC);
        assertThat(checkpointed.leaseOwner()).isNull();
        assertThat(checkpointed.leaseUntil()).isNull();
        assertThat(checkpointed.lastOutcomeCategory()).isEqualTo("AML_CLEAR");
    }

    @Test
    void checkpoint_ShouldRejectStaleOwner_WhenClaimOwnerDoesNotMatch() {
        UnderwritingExecution claimed = initial().claim(
                "worker-a",
                NOW,
                Duration.ofSeconds(15),
                3);

        assertThatThrownBy(() -> claimed.checkpoint(
                claimed.version(),
                UnderwritingStep.AML,
                "worker-b",
                "AML_CLEAR",
                NOW.plusSeconds(1)))
                .isInstanceOf(StaleUnderwritingExecutionException.class);
    }

    @Test
    void complete_ShouldCreateTerminalStateAndReleaseLease_WhenClaimIsCurrent() {
        UnderwritingExecution claimed = initial().claim(
                "worker-a",
                NOW,
                Duration.ofSeconds(15),
                3);

        UnderwritingExecution completed = claimed.complete(
                claimed.version(),
                UnderwritingStep.AML,
                "worker-a",
                "AML_HARD_HIT",
                NOW.plusSeconds(1));

        assertThat(completed.executionStatus())
                .isEqualTo(UnderwritingExecutionStatus.COMPLETED);
        assertThat(completed.currentStep()).isEqualTo(UnderwritingStep.COMPLETED);
        assertThat(completed.leaseOwner()).isNull();
        assertThat(completed.lastOutcomeCategory()).isEqualTo("AML_HARD_HIT");
    }

    @Test
    void failOperationally_ShouldKeepProviderStepAndSafeError_WhenClaimIsCurrent() {
        UnderwritingExecution claimed = initial().claim(
                "worker-a",
                NOW,
                Duration.ofSeconds(15),
                3);

        UnderwritingExecution failed = claimed.failOperationally(
                claimed.version(),
                UnderwritingStep.AML,
                "worker-a",
                "OPERATIONAL_FAILURE",
                "SERVICE_TOKEN_REJECTED",
                NOW.plusSeconds(1));

        assertThat(failed.executionStatus())
                .isEqualTo(UnderwritingExecutionStatus.OPERATIONAL_FAILED);
        assertThat(failed.currentStep()).isEqualTo(UnderwritingStep.AML);
        assertThat(failed.lastErrorCode()).isEqualTo("SERVICE_TOKEN_REJECTED");
        assertThat(failed.leaseOwner()).isNull();
    }

    @Test
    void claim_ShouldStopAtOperationalFailure_WhenAttemptLimitWasReached() {
        UnderwritingExecution first = initial().claim(
                "worker-a", NOW, Duration.ofSeconds(1), 3);
        UnderwritingExecution second = first.claim(
                "worker-b", NOW.plusSeconds(1), Duration.ofSeconds(1), 3);
        UnderwritingExecution third = second.claim(
                "worker-c", NOW.plusSeconds(2), Duration.ofSeconds(1), 3);
        UnderwritingExecution failed = third.claim(
                "worker-d", NOW.plusSeconds(3), Duration.ofSeconds(1), 3);

        assertThat(failed.executionStatus())
                .isEqualTo(UnderwritingExecutionStatus.OPERATIONAL_FAILED);
        assertThat(failed.attemptCount()).isEqualTo(3);
        assertThat(failed.lastErrorCode())
                .isEqualTo("UNDERWRITING_ATTEMPT_LIMIT_EXCEEDED");
        assertThat(failed.leaseOwner()).isNull();
    }

    private static UnderwritingExecution initial() {
        return UnderwritingExecution.initial(
                UUID.fromString("8bc1ad37-a0b4-46b1-a719-3864d55f406a"),
                UUID.fromString("dc922f8f-e9b8-46e9-99a8-b632058a1c18"),
                UUID.fromString("11111111-1111-4111-8111-111111111111"),
                NOW);
    }
}

