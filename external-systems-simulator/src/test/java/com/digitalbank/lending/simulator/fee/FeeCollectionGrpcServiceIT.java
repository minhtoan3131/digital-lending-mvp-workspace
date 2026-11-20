package com.digitalbank.lending.simulator.fee;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.fee.v1.CollectFeeResponse;
import com.digitalbank.lending.simulator.fee.v1.FeeCollectionOutcome;
import com.digitalbank.lending.simulator.fee.v1.Money;
import io.grpc.Status;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Protects the fee collection rules: one stored result for each fee operation ID, a fault profile
 * that never changes a stored result, and a journal that counts every call.
 */
class FeeCollectionGrpcServiceIT extends AbstractFeeGrpcIT {

    @Autowired
    private SimulatorFaultProfileService faultProfileService;

    @Test
    void collectFee_ShouldCollectAndJournalSuccess_WhenFeeOperationIsNew() {
        CollectFeeResponse response = feeStub().collectFee(validRequest());

        assertThat(response.getOutcome())
                .isEqualTo(FeeCollectionOutcome.FEE_COLLECTION_OUTCOME_COLLECTED);
        assertThat(response.getTransactionReference()).isNotBlank();
        assertThat(feeOperationCount()).isEqualTo(1);
        assertThat(feeJournalStatuses()).containsExactly("SUCCESS");
    }

    @Test
    void collectFee_ShouldReturnSameResult_WhenSameFeeOperationIsCalledTwice() {
        CollectFeeResponse first = feeStub().collectFee(validRequest());
        CollectFeeResponse second = feeStub().collectFee(validRequest());

        assertThat(second).isEqualTo(first);
        assertThat(feeOperationCount()).isEqualTo(1);
        assertThat(feeJournalStatuses()).containsExactlyInAnyOrder("SUCCESS", "REPLAYED");
    }

    @Test
    void collectFee_ShouldDeclineWithoutReference_WhenFeeDeclinedProfileIsActive() {
        faultProfileService.set("FEE_DECLINED");

        CollectFeeResponse response = feeStub().collectFee(validRequest());

        assertThat(response.getOutcome())
                .isEqualTo(FeeCollectionOutcome.FEE_COLLECTION_OUTCOME_DECLINED);
        assertThat(response.getTransactionReference()).isEmpty();
        assertThat(feeJournalStatuses()).containsExactly("BUSINESS_REJECTED");
    }

    @Test
    void collectFee_ShouldKeepCollectedResult_WhenFeeDeclinedProfileIsSetLater() {
        CollectFeeResponse first = feeStub().collectFee(validRequest());
        faultProfileService.set("FEE_DECLINED");

        CollectFeeResponse second = feeStub().collectFee(validRequest());

        assertThat(second).isEqualTo(first);
        assertThat(second.getOutcome())
                .isEqualTo(FeeCollectionOutcome.FEE_COLLECTION_OUTCOME_COLLECTED);
    }

    @Test
    void collectFee_ShouldKeepDeclinedResult_WhenProfileIsResetLater() {
        faultProfileService.set("FEE_DECLINED");
        CollectFeeResponse first = feeStub().collectFee(validRequest());
        faultProfileService.reset();

        CollectFeeResponse second = feeStub().collectFee(validRequest());

        assertThat(second).isEqualTo(first);
        assertThat(second.getOutcome())
                .isEqualTo(FeeCollectionOutcome.FEE_COLLECTION_OUTCOME_DECLINED);
    }

    @Test
    void collectFee_ShouldReturnUnavailableAndStoreNothing_WhenFeeUnavailableIsActive() {
        faultProfileService.set("FEE_UNAVAILABLE");

        assertStatus(() -> feeStub().collectFee(validRequest()), Status.Code.UNAVAILABLE);

        assertThat(feeOperationCount()).isZero();
        assertThat(feeJournalStatuses()).containsExactly("UNAVAILABLE");

        faultProfileService.reset();
        CollectFeeResponse response = feeStub().collectFee(validRequest());

        assertThat(response.getOutcome())
                .isEqualTo(FeeCollectionOutcome.FEE_COLLECTION_OUTCOME_COLLECTED);
        assertThat(feeJournalStatuses()).containsExactlyInAnyOrder("UNAVAILABLE", "SUCCESS");
    }

    @Test
    void collectFee_ShouldReturnUnavailable_WhenFeeUnavailableIsActiveForStoredOperation() {
        feeStub().collectFee(validRequest());
        faultProfileService.set("FEE_UNAVAILABLE");

        assertStatus(() -> feeStub().collectFee(validRequest()), Status.Code.UNAVAILABLE);

        assertThat(feeOperationCount()).isEqualTo(1);
        assertThat(feeJournalStatuses()).containsExactlyInAnyOrder("SUCCESS", "UNAVAILABLE");
    }

    @Test
    void collectFee_ShouldRejectWithoutJournal_WhenFeeAmountIsZero() {
        var request = validRequest().toBuilder()
                .setFeeAmount(Money.newBuilder().setAmount(0).setCurrency("VND"))
                .build();

        assertStatus(() -> feeStub().collectFee(request), Status.Code.INVALID_ARGUMENT);

        assertThat(journalCount()).isZero();
        assertThat(feeOperationCount()).isZero();
    }

    @Test
    void collectFee_ShouldRejectWithoutJournal_WhenIdempotencyKeyIsMissing() {
        assertStatus(
                () -> feeStub(FEE_TOKEN, CORRELATION_ID, null).collectFee(validRequest()),
                Status.Code.INVALID_ARGUMENT);

        assertThat(journalCount()).isZero();
    }

    @Test
    void collectFee_ShouldRejectWithoutJournal_WhenIdempotencyKeyIsNotUuidV4() {
        assertStatus(
                () -> feeStub(FEE_TOKEN, CORRELATION_ID, "not-a-uuid").collectFee(validRequest()),
                Status.Code.INVALID_ARGUMENT);

        assertThat(journalCount()).isZero();
    }

    @Test
    void collectFee_ShouldRejectWithoutJournal_WhenCorrelationIdIsMissing() {
        assertStatus(
                () -> feeStub(FEE_TOKEN, null, FEE_OPERATION_ID).collectFee(validRequest()),
                Status.Code.INVALID_ARGUMENT);

        assertThat(journalCount()).isZero();
    }
}
