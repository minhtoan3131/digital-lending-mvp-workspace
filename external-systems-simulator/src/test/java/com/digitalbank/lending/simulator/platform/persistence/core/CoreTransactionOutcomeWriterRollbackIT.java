package com.digitalbank.lending.simulator.platform.persistence.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willThrow;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.core.CoreTransactionTestData;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Protects the rule that the core transaction and its journal entry commit together or not at all.
 */
class CoreTransactionOutcomeWriterRollbackIT extends AbstractSimulatorSpringBootIT {

    private static final UUID CLIENT_TRANSACTION_REF =
            UUID.fromString("6f1c2c1e-6a3e-4b8e-9d55-3c1f0d2f9a10");
    private static final UUID CORRELATION_ID =
            UUID.fromString("44444444-4444-4444-8444-444444444444");

    @MockitoBean
    private SimulatorCallJournalWriter journalWriter;

    @Autowired
    private CoreTransactionOutcomeWriter writer;

    @Test
    void record_ShouldRollbackTransaction_WhenJournalWriteFails() {
        willThrow(new IllegalStateException("forced journal failure"))
                .given(journalWriter)
                .record(any());

        assertThatThrownBy(() -> writer.record(
                CoreTransactionTestData.booked(CLIENT_TRANSACTION_REF),
                CORRELATION_ID,
                false
        )).isInstanceOf(IllegalStateException.class);

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM simulator_core_transaction", Integer.class);
        assertThat(count).isZero();
    }
}
