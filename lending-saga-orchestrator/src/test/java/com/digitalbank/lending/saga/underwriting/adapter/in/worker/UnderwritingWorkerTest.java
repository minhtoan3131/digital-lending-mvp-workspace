package com.digitalbank.lending.saga.underwriting.adapter.in.worker;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.underwriting.application.port.in.ClaimUnderwritingExecutionCommand;
import com.digitalbank.lending.saga.underwriting.application.port.in.ClaimUnderwritingExecutionUseCase;
import com.digitalbank.lending.saga.underwriting.application.port.in.ExecuteUnderwritingUseCase;
import com.digitalbank.lending.saga.underwriting.domain.UnderwritingExecution;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Protects worker batch isolation and shutdown behavior without Spring scheduling.
 */
class UnderwritingWorkerTest {

    private static final Instant NOW = Instant.parse("2026-08-13T00:00:00Z");

    private static UnderwritingWorkerProperties properties() {
        return new UnderwritingWorkerProperties(
                true,
                "worker-test-1",
                Duration.ofMillis(500),
                10,
                Duration.ofSeconds(15),
                Duration.ofSeconds(1),
                3);
    }

    private static Clock fixedClock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }

    private static UnderwritingExecution firstClaimedExecution() {
        return claimedExecution(
                UUID.fromString("11111111-1111-4111-8111-111111111111"),
                UUID.fromString("22222222-2222-4222-8222-222222222222"),
                UUID.fromString("33333333-3333-4333-8333-333333333333"));
    }

    private static UnderwritingExecution secondClaimedExecution() {
        return claimedExecution(
                UUID.fromString("44444444-4444-4444-8444-444444444444"),
                UUID.fromString("55555555-5555-4555-8555-555555555555"),
                UUID.fromString("66666666-6666-4666-8666-666666666666"));
    }

    private static UnderwritingExecution claimedExecution(
            UUID executionId,
            UUID applicationId,
            UUID correlationId) {
        return UnderwritingExecution.initial(
                        executionId,
                        applicationId,
                        correlationId,
                        NOW)
                .claim("worker-test-1", NOW, Duration.ofSeconds(15), 3);
    }

    /**
     * Verifies that one failed execution does not prevent the next claimed item from running.
     */
    @Test
    void poll_ShouldContinueWithNextExecution_WhenOneExecutionFails() {
        UnderwritingExecution first = firstClaimedExecution();
        UnderwritingExecution second = secondClaimedExecution();

        Queue<UnderwritingExecution> claims =
                new ArrayDeque<>(List.of(first, second));

        ClaimUnderwritingExecutionUseCase claimUseCase =
                command -> Optional.ofNullable(claims.poll());

        List<UUID> executed = new ArrayList<>();

        ExecuteUnderwritingUseCase executeUseCase = execution -> {
            executed.add(execution.underwritingExecutionId());

            if (executed.size() == 1) {
                throw new IllegalStateException("Injected safe test failure");
            }
        };

        UnderwritingWorker worker =
                new UnderwritingWorker(
                        claimUseCase,
                        executeUseCase,
                        properties(),
                        fixedClock());

        worker.poll();

        assertThat(executed).containsExactly(
                first.underwritingExecutionId(),
                second.underwritingExecutionId());
    }

    /**
     * Verifies that shutdown blocks new claims before another polling run starts.
     */
    @Test
    void poll_ShouldNotClaimNewWork_AfterShutdownStarts() {
        List<ClaimUnderwritingExecutionCommand> claims = new ArrayList<>();

        ClaimUnderwritingExecutionUseCase claimUseCase = command -> {
            claims.add(command);
            return Optional.empty();
        };

        UnderwritingWorker worker =
                new UnderwritingWorker(
                        claimUseCase,
                        execution -> {
                        },
                        properties(),
                        fixedClock());

        worker.stopAcceptingWork();
        worker.poll();

        assertThat(claims).isEmpty();
    }


}
