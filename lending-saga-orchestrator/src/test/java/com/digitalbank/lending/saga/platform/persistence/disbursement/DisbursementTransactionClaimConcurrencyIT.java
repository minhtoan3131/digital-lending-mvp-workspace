package com.digitalbank.lending.saga.platform.persistence.disbursement;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.saga.AbstractSagaSpringBootIT;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementClaimRequest;
import com.digitalbank.lending.saga.disbursement.application.port.out.DisbursementTransactionStorePort;
import com.digitalbank.lending.saga.disbursement.application.service.DisbursementTransactionFactory;
import com.digitalbank.lending.saga.disbursement.domain.DisbursementTransaction;
import com.digitalbank.lending.saga.fixture.LoanApplicationRowFixture;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs two workers at the same time on real PostgreSQL. Worker A claims a transaction and keeps
 * its database transaction open. While A holds the row lock, worker B must get an empty result
 * at once and must not wait.
 */
class DisbursementTransactionClaimConcurrencyIT extends AbstractSagaSpringBootIT {

    private static final Instant CREATED_AT = Instant.parse("2026-11-17T10:00:00Z");
    private static final Instant CLAIMED_AT = Instant.parse("2026-11-17T10:01:00Z");
    private static final Duration LEASE_DURATION = Duration.ofSeconds(15);

    @Autowired
    private DisbursementTransactionStorePort store;

    @Autowired
    private DisbursementTransactionFactory factory;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void claimNext_ShouldReturnEmptyWithoutWaiting_WhenAnotherWorkerHoldsTheRow()
            throws Exception {
        UUID transactionId = insertTransaction().disbursementTransactionId();
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        CountDownLatch claimedByA = new CountDownLatch(1);
        CountDownLatch releaseA = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Optional<DisbursementTransaction>> workerA = executor.submit(
                    () -> transactionTemplate.execute(status -> {
                        Optional<DisbursementTransaction> claimed = claim("worker-a");
                        claimedByA.countDown();
                        awaitRelease(releaseA);
                        return claimed;
                    }));
            assertThat(claimedByA.await(5, TimeUnit.SECONDS))
                    .as("Worker A must claim the transaction")
                    .isTrue();

            Future<Optional<DisbursementTransaction>> workerB =
                    executor.submit(() -> claim("worker-b"));
            // A has not committed yet. B must finish before A is released.
            Optional<DisbursementTransaction> resultOfB = workerB.get(5, TimeUnit.SECONDS);

            releaseA.countDown();
            Optional<DisbursementTransaction> resultOfA = workerA.get(5, TimeUnit.SECONDS);

            assertThat(resultOfB).isEmpty();
            assertThat(resultOfA).isPresent();
            assertThat(resultOfA.orElseThrow().disbursementTransactionId())
                    .isEqualTo(transactionId);
            assertThat(storedRow(transactionId))
                    .containsEntry("lease_owner", "worker-a")
                    .containsEntry("attempt_count", 1);
        } finally {
            // Release A, so no thread is left waiting before the next test cleans the tables.
            releaseA.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(5, TimeUnit.SECONDS))
                    .as("Worker threads must stop before database cleanup")
                    .isTrue();
        }
    }

    private DisbursementTransaction insertTransaction() {
        UUID applicationId = UUID.randomUUID();
        LoanApplicationRowFixture.insertApprovedSigned(jdbcTemplate, applicationId);
        return store.insert(factory.create(applicationId, UUID.randomUUID(), CREATED_AT));
    }

    private Optional<DisbursementTransaction> claim(String workerId) {
        return store.claimNext(new DisbursementClaimRequest(workerId, CLAIMED_AT, LEASE_DURATION));
    }

    private static void awaitRelease(CountDownLatch releaseA) {
        try {
            if (!releaseA.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Worker A was not released in time");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("The test was interrupted", exception);
        }
    }

    private Map<String, Object> storedRow(UUID transactionId) {
        return jdbcTemplate.queryForMap(
                "SELECT lease_owner, attempt_count FROM disbursement_transaction WHERE id = ?",
                transactionId);
    }
}
