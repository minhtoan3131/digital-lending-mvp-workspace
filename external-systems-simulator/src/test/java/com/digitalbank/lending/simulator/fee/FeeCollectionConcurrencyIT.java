package com.digitalbank.lending.simulator.fee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willAnswer;

import com.digitalbank.lending.simulator.fee.v1.CollectFeeResponse;
import com.digitalbank.lending.simulator.fee.v1.FeeCollectionOutcome;
import com.digitalbank.lending.simulator.platform.persistence.fee.FeeOperationStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Runs fee collections with the same new fee operation ID at the same time. A barrier makes all
 * calls try to save together, so the database decides the winner.
 */
class FeeCollectionConcurrencyIT extends AbstractFeeGrpcIT {

    // Each call uses one database connection. The pool has 10.
    private static final int REQUEST_COUNT = 4;

    @MockitoSpyBean
    private FeeOperationStore store;

    @Test
    void collectFee_ShouldStoreOneResult_WhenSameNewFeeOperationRaces() throws Exception {
        holdCallsAfterEmptyLookup();

        List<CollectFeeResponse> responses = collectFeeAtTheSameTime();

        assertThat(feeOperationCount()).isEqualTo(1);
        assertThat(responses)
                .extracting(CollectFeeResponse::getOutcome)
                .containsOnly(FeeCollectionOutcome.FEE_COLLECTION_OUTCOME_COLLECTED);
        assertThat(responses)
                .extracting(CollectFeeResponse::getTransactionReference)
                .containsOnly(storedTransactionReference());
        assertThat(feeJournalStatuses()).containsExactlyInAnyOrderElementsOf(expectedStatuses());
    }

    /**
     * Makes each call wait for the others after it finds no stored result. A lookup that finds a
     * result does not wait. The writer does such a lookup after it loses the race.
     */
    private void holdCallsAfterEmptyLookup() {
        CyclicBarrier afterEmptyLookup = new CyclicBarrier(REQUEST_COUNT);
        willAnswer(invocation -> {
            Object result = invocation.callRealMethod();
            if (((Optional<?>) result).isEmpty()) {
                awaitBarrier(afterEmptyLookup);
            }
            return result;
        }).given(store).findByFeeOperationId(any(UUID.class));
    }

    private List<CollectFeeResponse> collectFeeAtTheSameTime() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(REQUEST_COUNT);
        try {
            List<Future<CollectFeeResponse>> futures = IntStream.range(0, REQUEST_COUNT)
                    .mapToObj(index -> executor.submit(() -> feeStub()
                            .withDeadlineAfter(10, TimeUnit.SECONDS)
                            .collectFee(validRequest())))
                    .toList();
            List<CollectFeeResponse> responses = new ArrayList<>();
            for (Future<CollectFeeResponse> future : futures) {
                responses.add(future.get(15, TimeUnit.SECONDS));
            }
            return responses;
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(5, TimeUnit.SECONDS))
                    .as("Call threads must stop before database cleanup")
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
            throw new IllegalStateException("Not all calls reached the barrier", exception);
        }
    }

    private String storedTransactionReference() {
        return jdbcTemplate.queryForObject(
                "SELECT transaction_reference FROM simulator_fee_operation WHERE fee_operation_id = ?",
                String.class,
                UUID.fromString(FEE_OPERATION_ID)
        );
    }

    // One call saves the result. Every other call returns the stored result.
    private static List<String> expectedStatuses() {
        List<String> statuses = new ArrayList<>(Collections.nCopies(REQUEST_COUNT - 1, "REPLAYED"));
        statuses.add("SUCCESS");
        return statuses;
    }
}
