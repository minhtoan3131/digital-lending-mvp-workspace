package com.digitalbank.lending.simulator.fee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willThrow;

import com.digitalbank.lending.simulator.platform.persistence.fee.FeeOperationOutcomeWriter;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Protects the rule that a database failure becomes a generic INTERNAL error.
 */
class FeeCollectionGrpcServiceFailureIT extends AbstractFeeGrpcIT {

    @MockitoBean
    private FeeOperationOutcomeWriter outcomeWriter;

    @Test
    void collectFee_ShouldReturnInternalWithGenericMessage_WhenDatabaseFails() {
        willThrow(new DataAccessResourceFailureException("forced database failure"))
                .given(outcomeWriter)
                .record(any(), any());

        assertThatThrownBy(() -> feeStub().collectFee(validRequest()))
                .isInstanceOfSatisfying(StatusRuntimeException.class, exception -> {
                    assertThat(exception.getStatus().getCode()).isEqualTo(Status.Code.INTERNAL);
                    assertThat(exception.getStatus().getDescription())
                            .isEqualTo("Fee collection could not be completed");
                });
        assertThat(feeOperationCount()).isZero();
    }
}
