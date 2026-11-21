package com.digitalbank.lending.saga.disbursement.application.port.out;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.disbursement.domain.DisbursementFee;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FeeCollectionRequestTest {

    private static final UUID FEE_OPERATION_ID =
            UUID.fromString("33333333-3333-4333-8333-333333333333");
    private static final UUID APPLICATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID CORRELATION_ID =
            UUID.fromString("44444444-4444-4444-8444-444444444444");
    private static final DisbursementFee FEE = new DisbursementFee(100_000L, "VND");

    @Test
    void constructor_ShouldAcceptRequest_WhenAllValuesArePresent() {
        assertThatCode(() -> new FeeCollectionRequest(
                FEE_OPERATION_ID, APPLICATION_ID, "ACC-000001", FEE, CORRELATION_ID))
                .doesNotThrowAnyException();
    }

    @Test
    void constructor_ShouldRejectRequest_WhenDebitAccountIsBlank() {
        assertThatThrownBy(() -> new FeeCollectionRequest(
                FEE_OPERATION_ID, APPLICATION_ID, " ", FEE, CORRELATION_ID))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("debitAccountRef must not be blank");
    }

    @Test
    void constructor_ShouldRejectRequest_WhenFeeOperationIdIsNull() {
        assertThatThrownBy(() -> new FeeCollectionRequest(
                null, APPLICATION_ID, "ACC-000001", FEE, CORRELATION_ID))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("feeOperationId must not be null");
    }

    @Test
    void constructor_ShouldRejectRequest_WhenFeeIsNull() {
        assertThatThrownBy(() -> new FeeCollectionRequest(
                FEE_OPERATION_ID, APPLICATION_ID, "ACC-000001", null, CORRELATION_ID))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("fee must not be null");
    }
}
