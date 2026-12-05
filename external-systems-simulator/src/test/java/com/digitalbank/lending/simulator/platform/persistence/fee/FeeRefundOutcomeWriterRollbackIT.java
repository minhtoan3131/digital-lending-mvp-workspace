package com.digitalbank.lending.simulator.platform.persistence.fee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willThrow;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.fee.FeeOperationOutcome;
import com.digitalbank.lending.simulator.fee.FeeOperationOutcomeTestData;
import com.digitalbank.lending.simulator.fee.FeeRefundCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** A refund must roll back when its journal entry cannot be saved. */
class FeeRefundOutcomeWriterRollbackIT extends AbstractSimulatorSpringBootIT {

    @MockitoBean
    private SimulatorCallJournalWriter journalWriter;

    @Autowired
    private FeeOperationOutcomeWriter feeWriter;

    @Autowired
    private FeeRefundOutcomeWriter refundWriter;

    @Test
    void record_ShouldRollbackRefund_WhenJournalWriteFails() {
        UUID correlationId = UUID.randomUUID();
        FeeOperationOutcome fee = feeWriter.record(
                FeeOperationOutcomeTestData.collected(UUID.randomUUID()), correlationId);
        FeeRefundCommand command = new FeeRefundCommand(UUID.randomUUID(), fee.feeOperationId(),
                fee.applicationReference(), fee.feeAmount());
        willThrow(new IllegalStateException("forced journal failure"))
                .given(journalWriter).record(any());

        assertThatThrownBy(() -> refundWriter.record(command, correlationId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("forced journal failure");

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM simulator_fee_refund", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM simulator_fee_operation", Integer.class)).isEqualTo(1);
    }
}
