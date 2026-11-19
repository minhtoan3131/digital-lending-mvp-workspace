package com.digitalbank.lending.simulator.platform.persistence.fee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willThrow;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.fee.FeeOperationOutcomeTestData;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Protects the rule that the fee result and its journal entry commit together or not at all.
 */
class FeeOperationOutcomeWriterRollbackIT extends AbstractSimulatorSpringBootIT {

    private static final UUID FEE_OPERATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID CORRELATION_ID =
            UUID.fromString("44444444-4444-4444-8444-444444444444");

    @MockitoBean
    private SimulatorCallJournalWriter journalWriter;

    @Autowired
    private FeeOperationOutcomeWriter writer;

    @Test
    void record_ShouldRollbackOutcome_WhenJournalWriteFails() {
        willThrow(new IllegalStateException("forced journal failure"))
                .given(journalWriter)
                .record(any());

        assertThatThrownBy(() -> writer.record(
                FeeOperationOutcomeTestData.collected(FEE_OPERATION_ID),
                CORRELATION_ID
        )).isInstanceOf(IllegalStateException.class);

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM simulator_fee_operation", Integer.class);
        assertThat(count).isZero();
    }
}
