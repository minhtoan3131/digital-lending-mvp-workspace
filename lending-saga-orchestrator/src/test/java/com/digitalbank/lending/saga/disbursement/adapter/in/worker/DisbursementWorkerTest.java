package com.digitalbank.lending.saga.disbursement.adapter.in.worker;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.disbursement.application.port.in.ClaimDisbursementTransactionCommand;
import com.digitalbank.lending.saga.disbursement.application.port.in.ClaimDisbursementTransactionUseCase;
import com.digitalbank.lending.saga.disbursement.application.port.in.ExecuteDisbursementUseCase;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.disbursement.domain.StaleDisbursementTransactionException;
import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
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
 * Protects the worker rules without Spring scheduling: batch limit, failure isolation, claim
 * failure and shutdown.
 */
class DisbursementWorkerTest {

    private static final Instant NOW = Instant.parse("2026-11-20T00:00:00Z");
    private static final String WORKER_ID = "worker-test-1";
    private static final Duration LEASE = Duration.ofSeconds(15);

    private static DisbursementWorkerProperties properties(int batchSize) {
        return new DisbursementWorkerProperties(
                true,
                WORKER_ID,
                Duration.ofMillis(500),
                batchSize,
                LEASE,
                Duration.ofSeconds(1),
                Duration.ofSeconds(5),
                Duration.ofMinutes(30));
    }

    private static DisbursementWorker worker(
            ClaimDisbursementTransactionUseCase claimUseCase,
            ExecuteDisbursementUseCase executeUseCase,
            int batchSize) {
        return new DisbursementWorker(
                claimUseCase,
                executeUseCase,
                properties(batchSize),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static DisbursementTransaction ticket(String prefix) {
        return DisbursementTransaction.initial(
                UUID.fromString(prefix + "1111-4111-8111-111111111111"),
                UUID.fromString(prefix + "2222-4222-8222-222222222222"),
                UUID.fromString(prefix + "3333-4333-8333-333333333333"),
                UUID.fromString(prefix + "4444-4444-8444-444444444444"),
                NOW);
    }

    @Test
    void poll_ShouldContinueWithNextTicket_WhenOneTicketFails() {
        DisbursementTransaction first = ticket("aaaaaaaa-");
        DisbursementTransaction second = ticket("bbbbbbbb-");
        Queue<DisbursementTransaction> queue = new ArrayDeque<>(List.of(first, second));
        List<UUID> executed = new ArrayList<>();

        DisbursementWorker worker = worker(
                command -> Optional.ofNullable(queue.poll()),
                ticket -> {
                    executed.add(ticket.disbursementTransactionId());
                    if (executed.size() == 1) {
                        throw new IllegalStateException("Injected test failure");
                    }
                },
                10);

        worker.poll();

        assertThat(executed).containsExactly(
                first.disbursementTransactionId(), second.disbursementTransactionId());
    }

    @Test
    void poll_ShouldContinueWithNextTicket_WhenOneTicketIsStale() {
        DisbursementTransaction first = ticket("aaaaaaaa-");
        DisbursementTransaction second = ticket("bbbbbbbb-");
        Queue<DisbursementTransaction> queue = new ArrayDeque<>(List.of(first, second));
        List<UUID> executed = new ArrayList<>();

        DisbursementWorker worker = worker(
                command -> Optional.ofNullable(queue.poll()),
                ticket -> {
                    executed.add(ticket.disbursementTransactionId());
                    if (executed.size() == 1) {
                        throw new StaleDisbursementTransactionException();
                    }
                },
                10);

        worker.poll();

        assertThat(executed).containsExactly(
                first.disbursementTransactionId(), second.disbursementTransactionId());
    }

    /**
     * A claim failure means the database has a problem. The run stops, and the next scheduled run
     * tries again.
     */
    @Test
    void poll_ShouldStopRun_WhenClaimFails() {
        List<ClaimDisbursementTransactionCommand> claims = new ArrayList<>();
        List<UUID> executed = new ArrayList<>();

        DisbursementWorker worker = worker(
                command -> {
                    claims.add(command);
                    throw new IllegalStateException("Injected test failure");
                },
                ticket -> executed.add(ticket.disbursementTransactionId()),
                10);

        worker.poll();

        assertThat(claims).hasSize(1);
        assertThat(executed).isEmpty();
    }

    @Test
    void poll_ShouldNotClaimNewWork_AfterShutdownStarts() {
        List<ClaimDisbursementTransactionCommand> claims = new ArrayList<>();

        DisbursementWorker worker = worker(
                command -> {
                    claims.add(command);
                    return Optional.empty();
                },
                ticket -> { },
                10);

        worker.stopAcceptingWork();
        worker.poll();

        assertThat(claims).isEmpty();
    }

    /**
     * The worker claims one ticket at a time, with the configured owner, the clock time and the
     * lease, and it stops at the batch size.
     */
    @Test
    void poll_ShouldClaimOneTicketAtATime_UpToBatchSize() {
        Queue<DisbursementTransaction> queue = new ArrayDeque<>(
                List.of(ticket("aaaaaaaa-"), ticket("bbbbbbbb-"), ticket("cccccccc-")));
        List<ClaimDisbursementTransactionCommand> claims = new ArrayList<>();
        List<UUID> executed = new ArrayList<>();

        DisbursementWorker worker = worker(
                command -> {
                    claims.add(command);
                    return Optional.ofNullable(queue.poll());
                },
                ticket -> executed.add(ticket.disbursementTransactionId()),
                2);

        worker.poll();

        assertThat(executed).hasSize(2);
        assertThat(queue).hasSize(1);
        assertThat(claims).hasSize(2);
        assertThat(claims.get(0).leaseOwner()).isEqualTo(WORKER_ID);
        assertThat(claims.get(0).claimedAt()).isEqualTo(NOW);
        assertThat(claims.get(0).leaseDuration()).isEqualTo(LEASE);
    }

    /**
     * The correlation ID of the ticket is set while the ticket runs, and it is gone after the
     * run, even when the ticket fails.
     */
    @Test
    void poll_ShouldSetAndClearCorrelationId_WhenTicketRuns() {
        DisbursementTransaction ticket = ticket("aaaaaaaa-");
        Queue<DisbursementTransaction> queue = new ArrayDeque<>(List.of(ticket));
        List<String> seen = new ArrayList<>();

        DisbursementWorker worker = worker(
                command -> Optional.ofNullable(queue.poll()),
                claimed -> {
                    seen.add(CorrelationContext.currentOrNull());
                    throw new IllegalStateException("Injected test failure");
                },
                10);

        worker.poll();

        assertThat(seen).containsExactly(ticket.correlationId().toString());
        assertThat(CorrelationContext.currentOrNull()).isNull();
    }
}
