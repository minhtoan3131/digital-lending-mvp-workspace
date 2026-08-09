package com.digitalbank.lending.saga.loanapplication.internal;

import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.command;
import static com.digitalbank.lending.saga.loanapplication.internal
        .SubmitApplicationIntegrationTestFixtures.logicalKey;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyCompletion;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyPayloadConflictException;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordData;
import com.digitalbank.lending.saga.idempotency.api.IdempotencyRecordStore;
import com.digitalbank.lending.saga.idempotency.api.LogicalIdempotencyKey;
import com.digitalbank.lending.saga.idempotency.api.NewIdempotencyRecord;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationData;
import com.digitalbank.lending.saga.loanapplication.api.LoanApplicationStore;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationCommand;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationResult;
import com.digitalbank.lending.saga.loanapplication.api.SubmitApplicationUseCase;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.digitalbank.lending.saga.underwriting.application.port.out.UnderwritingExecutionStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

/**
 * Proves concurrent submit uniqueness with the real PostgreSQL constraint.
 *
 * <p>A test-only store decorator pauses the first two logical-key lookups at
 * a barrier. Both callers therefore observe the request as absent before they
 * compete at the database insert. The decorator delegates every persistence
 * operation to the real JPA store.</p>
 */
@Timeout(20)
@Import(SubmitApplicationConcurrencyIT.ConcurrencyTestConfiguration.class)
class SubmitApplicationConcurrencyIT extends AbstractSagaSpringBootIT {

    @Autowired
    private SubmitApplicationUseCase submitApplicationUseCase;

    @Autowired
    private SubmitApplicationFingerprint fingerprint;

    @Autowired
    private LoanApplicationStore loanApplicationStore;

    @Autowired
    private CoordinatedIdempotencyRecordStore idempotencyRecordStore;

    @Autowired
    private UnderwritingExecutionStore underwritingExecutionStore;


    /**
     * Verifies that identical concurrent commands create one resource and one
     * stable result. The losing insert is resolved as a replay, not a database
     * error.
     */
    @Test
    void submit_ShouldCreateOneResourceAndReplayLoser_WhenDuplicatesRace()
            throws Exception {
        List<ConcurrentSubmitOutcome> outcomes =
                submitConcurrently(command(), command());

        assertThat(outcomes).allMatch(ConcurrentSubmitOutcome::succeeded);
        assertThat(outcomes)
                .extracting(outcome -> outcome.result().replayed())
                .containsExactlyInAnyOrder(false, true);
        assertThat(outcomes)
                .extracting(outcome -> outcome.result().acceptance())
                .containsOnly(outcomes.getFirst().result().acceptance());
        assertThat(loanApplicationStore.count()).isEqualTo(1);
        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
        assertThat(documentCount()).isEqualTo(1);

        assertThat(underwritingExecutionStore.count()).isEqualTo(1);

    }

    /**
     * Verifies that different concurrent payloads select one durable winner.
     * The other caller receives a payload conflict and cannot change the
     * winner's application, hash, or snapshot.
     */
    @Test
    void submit_ShouldKeepWinningPayloadAndRejectLoser_WhenConflictsRace()
            throws Exception {
        List<ConcurrentSubmitOutcome> outcomes =
                submitConcurrently(command(), command(60_000_000L));

        List<ConcurrentSubmitOutcome> successes = outcomes.stream()
                .filter(ConcurrentSubmitOutcome::succeeded)
                .toList();
        List<ConcurrentSubmitOutcome> failures = outcomes.stream()
                .filter(outcome -> !outcome.succeeded())
                .toList();

        assertThat(successes).hasSize(1);
        assertThat(failures).hasSize(1);
        assertThat(failures.getFirst().failure())
                .isInstanceOf(IdempotencyPayloadConflictException.class);

        ConcurrentSubmitOutcome winner = successes.getFirst();
        UUID applicationId = winner.result().acceptance().loanApplicationId();
        LoanApplicationData stored =
                loanApplicationStore.findById(applicationId).orElseThrow();
        IdempotencyRecordData record =
                idempotencyRecordStore.find(logicalKey()).orElseThrow();
        RequestFingerprint winningFingerprint =
                fingerprint.create(winner.command());

        assertThat(winner.result().replayed()).isFalse();
        assertThat(stored.requestedAmount())
                .isEqualTo(winner.command().requestedAmount());
        assertThat(record.requestHash()).isEqualTo(winningFingerprint.hash());
        assertThat(record.fingerprintVersion())
                .isEqualTo(winningFingerprint.version());
        assertThat(record.resourceId()).isEqualTo(applicationId);
        assertThat(record.responseSnapshot())
                .contains(applicationId.toString());
        assertThat(loanApplicationStore.count()).isEqualTo(1);
        assertThat(idempotencyRecordStore.count()).isEqualTo(1);
        assertThat(documentCount()).isEqualTo(1);

        assertThat(underwritingExecutionStore.count()).isEqualTo(1);

    }

    private List<ConcurrentSubmitOutcome> submitConcurrently(
            SubmitApplicationCommand firstCommand,
            SubmitApplicationCommand secondCommand) throws Exception {
        idempotencyRecordStore.coordinateNextTwoLookups();

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<ConcurrentSubmitOutcome> first = executor.submit(
                    () -> capture(firstCommand));
            Future<ConcurrentSubmitOutcome> second = executor.submit(
                    () -> capture(secondCommand));

            return List.of(
                    first.get(10, SECONDS),
                    second.get(10, SECONDS));
        }
    }

    private ConcurrentSubmitOutcome capture(SubmitApplicationCommand command) {
        try {
            return ConcurrentSubmitOutcome.success(
                    command,
                    submitApplicationUseCase.submit(command));
        } catch (RuntimeException exception) {
            return ConcurrentSubmitOutcome.failure(command, exception);
        }
    }

    private int documentCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM loan_document_reference",
                Integer.class);
        return count == null ? 0 : count;
    }

    private record ConcurrentSubmitOutcome(
            SubmitApplicationCommand command,
            SubmitApplicationResult result,
            RuntimeException failure) {

        static ConcurrentSubmitOutcome success(
                SubmitApplicationCommand command,
                SubmitApplicationResult result) {
            return new ConcurrentSubmitOutcome(command, result, null);
        }

        static ConcurrentSubmitOutcome failure(
                SubmitApplicationCommand command,
                RuntimeException failure) {
            return new ConcurrentSubmitOutcome(command, null, failure);
        }

        boolean succeeded() {
            return failure == null;
        }
    }

    @TestConfiguration
    static class ConcurrencyTestConfiguration {

        /**
         * Wraps the production JPA store without replacing its persistence
         * behavior. The bean is primary only inside this test context.
         */
        @Bean
        @Primary
        CoordinatedIdempotencyRecordStore coordinatedIdempotencyRecordStore(
                @Qualifier("jpaIdempotencyRecordStore")
                IdempotencyRecordStore delegate) {
            return new CoordinatedIdempotencyRecordStore(delegate);
        }
    }

    /**
     * Coordinates only the first two reads, then delegates normally.
     *
     * <p>This helper does not choose the winner. PostgreSQL still decides
     * which insert satisfies the logical-request unique constraint.</p>
     */
    static final class CoordinatedIdempotencyRecordStore
            implements IdempotencyRecordStore {

        private final IdempotencyRecordStore delegate;
        private final AtomicReference<CyclicBarrier> lookupBarrier =
                new AtomicReference<>();
        private final AtomicInteger coordinatedLookups = new AtomicInteger();

        CoordinatedIdempotencyRecordStore(IdempotencyRecordStore delegate) {
            this.delegate = delegate;
        }

        void coordinateNextTwoLookups() {
            coordinatedLookups.set(0);
            lookupBarrier.set(new CyclicBarrier(2));
        }

        @Override
        public IdempotencyRecordData insertProcessing(NewIdempotencyRecord newRecord) {
            return delegate.insertProcessing(newRecord);
        }

        @Override
        public IdempotencyRecordData complete(
                UUID idempotencyRecordId,
                IdempotencyCompletion completion,
                Instant completedAt) {
            return delegate.complete(
                    idempotencyRecordId,
                    completion,
                    completedAt);
        }

        @Override
        public Optional<IdempotencyRecordData> find(LogicalIdempotencyKey logicalKey) {
            Optional<IdempotencyRecordData> result = delegate.find(logicalKey);
            CyclicBarrier barrier = lookupBarrier.get();
            int lookupNumber = coordinatedLookups.getAndIncrement();
            if (result.isEmpty() && barrier != null && lookupNumber < 2) {
                await(barrier);
            }
            return result;
        }

        @Override
        public long count() {
            return delegate.count();
        }

        private static void await(CyclicBarrier barrier) {
            try {
                barrier.await(5, SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(
                        "Concurrent submit test was interrupted",
                        exception);
            } catch (BrokenBarrierException | TimeoutException exception) {
                throw new IllegalStateException(
                        "Both submit calls did not reach the admission barrier",
                        exception);
            }
        }
    }
}

