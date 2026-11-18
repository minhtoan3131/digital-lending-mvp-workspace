package com.digitalbank.lending.saga.disbursement.application.service;

import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.APPROVED_AMOUNT;
import static com.digitalbank.lending.saga.disbursement.application.service.ConfirmDisbursementFixture.command;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willAnswer;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementCommand;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementResult;
import com.digitalbank.lending.saga.disbursement.application.port.in.ConfirmDisbursementUseCase;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import com.digitalbank.lending.saga.loanapplication.api.ApplicationStateConflictException;
import com.digitalbank.lending.saga.loanapplication.api.ConcurrentLoanApplicationUpdateException;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Runs confirmations at the same time on real PostgreSQL.
 *
 * <p>A barrier holds all requests right after they read the application. Every request then
 * sees the application as APPROVED, so the database constraints must decide the winner. The
 * tests do not assume which request wins.</p>
 */
class ConfirmDisbursementConcurrencyIT extends AbstractSagaSpringBootIT {

    // Keep this at or below hikari.maximum-pool-size in application-test.yml.
    private static final int REQUEST_COUNT = 4;

    @Autowired
    private ConfirmDisbursementUseCase useCase;

    @MockitoSpyBean
    private LoanApplicationStore loanApplicationStore;

    @Test
    void confirm_ShouldCreateOneTicket_WhenRequestsWithDifferentKeysRace() throws Exception {
        UUID applicationId = insertApplication();
        List<ConfirmDisbursementCommand> commands = IntStream.range(0, REQUEST_COUNT)
                .mapToObj(index -> command(applicationId, UUID.randomUUID(), APPROVED_AMOUNT))
                .toList();

        List<Attempt> attempts = race(commands);

        assertThat(attempts).filteredOn(Attempt::succeeded).hasSize(1);
        assertThat(attempts).filteredOn(attempt -> !attempt.succeeded())
                .hasSize(REQUEST_COUNT - 1)
                .allSatisfy(loser -> assertThat(loser.failureType()).isIn(
                        ApplicationStateConflictException.class,
                        ConcurrentLoanApplicationUpdateException.class));
        Attempt winner = attempts.stream().filter(Attempt::succeeded).findFirst().orElseThrow();
        assertThat(winner.result().replayed()).isFalse();
        assertThat(count("disbursement_transaction")).isEqualTo(1);
        assertThat(ticketId(applicationId))
                .isEqualTo(winner.result().acceptance().disbursementTransactionId());
        assertThat(count("idempotency_record")).isEqualTo(1);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(applicationVersion(applicationId)).isEqualTo(1L);
        assertThat(count("security_audit_event")).isZero();
    }

    @Test
    void confirm_ShouldReturnSameTicket_WhenRequestsWithSameKeyRace() throws Exception {
        UUID applicationId = insertApplication();
        List<ConfirmDisbursementCommand> commands =
                Collections.nCopies(REQUEST_COUNT, command(applicationId));

        List<Attempt> attempts = race(commands);

        assertThat(attempts).allSatisfy(attempt -> assertThat(attempt.failureType()).isNull());
        assertThat(attempts).filteredOn(attempt -> !attempt.result().replayed()).hasSize(1);
        assertThat(attempts).filteredOn(attempt -> attempt.result().replayed())
                .hasSize(REQUEST_COUNT - 1);
        assertThat(count("disbursement_transaction")).isEqualTo(1);
        UUID ticketId = ticketId(applicationId);
        assertThat(attempts)
                .extracting(attempt -> attempt.result().acceptance().disbursementTransactionId())
                .containsOnly(ticketId);
        assertThat(count("idempotency_record")).isEqualTo(1);
        assertThat(applicationStatus(applicationId)).isEqualTo("DISBURSING");
        assertThat(applicationVersion(applicationId)).isEqualTo(1L);
        assertThat(count("security_audit_event")).isZero();
    }

    /**
     * Runs each command on its own thread and returns after all of them finish. The barrier makes
     * every request read the application before any request writes.
     */
    private List<Attempt> race(List<ConfirmDisbursementCommand> commands) throws Exception {
        CyclicBarrier afterRead = new CyclicBarrier(commands.size());
        willAnswer(invocation -> {
            Object application = invocation.callRealMethod();
            awaitBarrier(afterRead);
            return application;
        }).given(loanApplicationStore).findById(any(UUID.class));

        ExecutorService executor = Executors.newFixedThreadPool(commands.size());
        List<Future<Attempt>> futures = commands.stream()
                .map(command -> executor.submit(() -> attempt(command)))
                .toList();
        try {
            List<Attempt> attempts = new ArrayList<>();
            for (Future<Attempt> future : futures) {
                attempts.add(future.get(15, TimeUnit.SECONDS));
            }
            return attempts;
        } finally {
            // Stop unfinished threads, so they cannot write after the next test cleans the tables.
            futures.stream().filter(future -> !future.isDone()).forEach(f -> f.cancel(true));
            executor.shutdownNow();
            assertThat(executor.awaitTermination(5, TimeUnit.SECONDS))
                    .as("Confirmation threads must stop before database cleanup")
                    .isTrue();
        }
    }

    private static void awaitBarrier(CyclicBarrier barrier) {
        try {
            barrier.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("The test was interrupted", exception);
        } catch (BrokenBarrierException | TimeoutException exception) {
            throw new IllegalStateException("Not all requests reached the barrier", exception);
        }
    }

    // Keeps only the type of a failure. The message may hold data from the database.
    private Attempt attempt(ConfirmDisbursementCommand command) {
        try {
            return new Attempt(useCase.confirm(command), null);
        } catch (RuntimeException exception) {
            return new Attempt(null, exception.getClass());
        }
    }

    private UUID insertApplication() {
        UUID applicationId = UUID.randomUUID();
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, applicationId);
        return applicationId;
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private UUID ticketId(UUID applicationId) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM disbursement_transaction WHERE loan_application_id = ?",
                UUID.class,
                applicationId);
    }

    private String applicationStatus(UUID applicationId) {
        return jdbcTemplate.queryForObject(
                "SELECT application_status FROM loan_application WHERE id = ?",
                String.class,
                applicationId);
    }

    private long applicationVersion(UUID applicationId) {
        return jdbcTemplate.queryForObject(
                "SELECT version FROM loan_application WHERE id = ?", Long.class, applicationId);
    }

    private record Attempt(
            ConfirmDisbursementResult result,
            Class<? extends Throwable> failureType) {

        boolean succeeded() {
            return failureType == null && !result.replayed();
        }
    }
}
