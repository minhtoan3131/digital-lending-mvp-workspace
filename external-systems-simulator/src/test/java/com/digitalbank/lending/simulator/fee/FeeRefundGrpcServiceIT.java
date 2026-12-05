package com.digitalbank.lending.simulator.fee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.willAnswer;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.fee.v1.FeeRefundOutcome;
import com.digitalbank.lending.simulator.fee.v1.Money;
import com.digitalbank.lending.simulator.fee.v1.RefundFeeRequest;
import com.digitalbank.lending.simulator.fee.v1.RefundFeeResponse;
import com.digitalbank.lending.simulator.platform.persistence.fee.FeeOperationStore;
import io.grpc.Status;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** Exercises the refund contract through the same secured gRPC service as fee collection. */
class FeeRefundGrpcServiceIT extends AbstractFeeGrpcIT {

    private static final String REFUND_ID = "55555555-5555-4555-8555-555555555555";
    private static final String SECOND_REFUND_ID = "66666666-6666-4666-8666-666666666666";

    @Autowired
    private SimulatorFaultProfileService faultProfileService;

    @MockitoSpyBean
    private FeeOperationStore feeStore;

    @Test
    void refundFee_ShouldReturnStoredReference_WhenRefundIsRetried() {
        feeStub().collectFee(validRequest());

        RefundFeeResponse first = refund(REFUND_ID, request());
        RefundFeeResponse replay = refund(REFUND_ID, request());

        assertThat(first.getOutcome()).isEqualTo(FeeRefundOutcome.FEE_REFUND_OUTCOME_REFUNDED);
        assertThat(first.getRefundReference()).isNotBlank();
        assertThat(replay).isEqualTo(first);
        assertThat(refundCount()).isEqualTo(1);
        var row = jdbcTemplate.queryForMap("SELECT * FROM simulator_fee_refund");
        assertThat(row).containsEntry("refund_operation_id", UUID.fromString(REFUND_ID))
                .containsEntry("fee_operation_id", UUID.fromString(FEE_OPERATION_ID))
                .containsEntry("application_reference", UUID.fromString(APPLICATION_REFERENCE))
                .containsEntry("refund_reference", first.getRefundReference())
                .containsEntry("refund_amount", 100_000L)
                .containsEntry("currency", "VND");
        assertThat(row.get("recorded_at")).isNotNull();
        assertThat(refundJournalStatuses()).containsExactlyInAnyOrder("SUCCESS", "REPLAYED");
        assertThat(feeOperationCount()).isEqualTo(1);
    }

    @Test
    void refundFee_ShouldFailPrecondition_WhenFeeDoesNotExist() {
        assertStatus(() -> refund(REFUND_ID, request()), Status.Code.FAILED_PRECONDITION);
        assertThat(refundCount()).isZero();
    }

    @Test
    void refundFee_ShouldFailPrecondition_WhenFeeWasDeclined() {
        faultProfileService.set("FEE_DECLINED");
        feeStub().collectFee(validRequest());

        assertStatus(() -> refund(REFUND_ID, request()), Status.Code.FAILED_PRECONDITION);
        assertThat(refundCount()).isZero();
    }

    @Test
    void refundFee_ShouldRejectDifferentAmountOrApplication() {
        feeStub().collectFee(validRequest());
        RefundFeeRequest wrongAmount = request().toBuilder()
                .setRefundAmount(Money.newBuilder().setAmount(1).setCurrency("VND")).build();
        RefundFeeRequest wrongApplication = request().toBuilder()
                .setApplicationReference(UUID.randomUUID().toString()).build();

        assertStatus(() -> refund(REFUND_ID, wrongAmount), Status.Code.INVALID_ARGUMENT);
        assertStatus(() -> refund(REFUND_ID, wrongApplication), Status.Code.INVALID_ARGUMENT);
        assertThat(refundCount()).isZero();
    }

    @Test
    void refundFee_ShouldReturnUnavailableAndAllowRetry_WhenFeeServiceRecovers() {
        feeStub().collectFee(validRequest());
        faultProfileService.set("FEE_UNAVAILABLE");

        assertStatus(() -> refund(REFUND_ID, request()), Status.Code.UNAVAILABLE);
        assertThat(refundCount()).isZero();
        assertThat(refundJournalStatuses()).containsExactly("UNAVAILABLE");

        faultProfileService.reset();
        RefundFeeResponse refunded = refund(REFUND_ID, request());
        faultProfileService.set("FEE_UNAVAILABLE");

        assertStatus(() -> refund(REFUND_ID, request()), Status.Code.UNAVAILABLE);
        assertThat(refunded.getRefundReference()).isNotBlank();
        assertThat(refundCount()).isEqualTo(1);
        assertThat(refundJournalStatuses()).containsExactlyInAnyOrder(
                "UNAVAILABLE", "SUCCESS", "UNAVAILABLE");
    }

    @Test
    void refundFee_ShouldRejectSecondOperation_ForSameOriginalFee() {
        feeStub().collectFee(validRequest());
        RefundFeeResponse first = refund(REFUND_ID, request());

        assertStatus(() -> refund(SECOND_REFUND_ID, request()), Status.Code.FAILED_PRECONDITION);
        assertThat(refund(REFUND_ID, request())).isEqualTo(first);
        assertThat(refundCount()).isEqualTo(1);
        assertThat(refundJournalStatuses()).containsExactlyInAnyOrder("SUCCESS", "REPLAYED");
    }

    /** Forces both calls past the first refund lookup before either can insert. */
    @Test
    void refundFee_ShouldStoreOneResult_WhenSameOperationRaces() throws Exception {
        feeStub().collectFee(validRequest());
        CyclicBarrier beforeInsert = new CyclicBarrier(2);
        willAnswer(invocation -> {
            Object fee = invocation.callRealMethod();
            beforeInsert.await(5, TimeUnit.SECONDS);
            return fee;
        }).given(feeStore).findByFeeOperationId(UUID.fromString(FEE_OPERATION_ID));

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<RefundFeeResponse> first = executor.submit(this::refundWithLongDeadline);
            Future<RefundFeeResponse> second = executor.submit(this::refundWithLongDeadline);

            RefundFeeResponse response = first.get(12, TimeUnit.SECONDS);
            assertThat(response.getRefundReference()).isNotBlank();
            assertThat(second.get(12, TimeUnit.SECONDS)).isEqualTo(response);
        }

        assertThat(refundCount()).isEqualTo(1);
        assertThat(refundJournalStatuses()).containsExactlyInAnyOrder("SUCCESS", "REPLAYED");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"not-a-uuid", "55555555-5555-1555-8555-555555555555"})
    void refundFee_ShouldRejectInvalidIdempotencyKey(String key) {
        assertStatus(() -> refund(key, request()), Status.Code.INVALID_ARGUMENT);
        assertThat(refundCount()).isZero();
        assertThat(refundJournalStatuses()).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"invalid-token", "saga-rule-token"})
    void refundFee_ShouldEnforceFeeScopeBeforeWriting(String token) {
        Status.Code expected = "saga-rule-token".equals(token)
                ? Status.Code.PERMISSION_DENIED : Status.Code.UNAUTHENTICATED;
        assertStatus(
                () -> feeStub(token, CORRELATION_ID, REFUND_ID).refundFee(request()), expected);
        assertThat(refundCount()).isZero();
        assertThat(journalCount()).isZero();
    }

    private RefundFeeResponse refund(String operationId, RefundFeeRequest request) {
        return feeStub(FEE_TOKEN, CORRELATION_ID, operationId).refundFee(request);
    }

    private RefundFeeResponse refundWithLongDeadline() {
        return feeStub(FEE_TOKEN, CORRELATION_ID, REFUND_ID)
                .withDeadlineAfter(10, TimeUnit.SECONDS).refundFee(request());
    }

    private static RefundFeeRequest request() {
        return RefundFeeRequest.newBuilder()
                .setFeeOperationId(FEE_OPERATION_ID)
                .setApplicationReference(APPLICATION_REFERENCE)
                .setRefundAmount(validRequest().getFeeAmount())
                .build();
    }

    private Integer refundCount() {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM simulator_fee_refund", Integer.class);
    }

    private List<String> refundJournalStatuses() {
        return jdbcTemplate.queryForList(
                "SELECT result_status FROM simulator_call_journal WHERE call_name = 'FEE_REFUND'",
                String.class);
    }
}
