package com.digitalbank.lending.simulator.platform.persistence.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.core.CoreTransaction;
import com.digitalbank.lending.simulator.core.CoreTransactionTestData;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Protects the rule that each client transaction reference has one stored transaction, and that
 * every call is counted in the journal.
 */
class CoreTransactionOutcomeWriterIT extends AbstractSimulatorSpringBootIT {

    private static final UUID CLIENT_TRANSACTION_REF =
            UUID.fromString("6f1c2c1e-6a3e-4b8e-9d55-3c1f0d2f9a10");
    private static final UUID CORRELATION_ID =
            UUID.fromString("44444444-4444-4444-8444-444444444444");

    @Autowired
    private CoreTransactionOutcomeWriter writer;

    @Autowired
    private CoreTransactionStore store;

    @Test
    void record_ShouldStoreTransactionAndJournalSuccess_WhenReferenceIsNew() {
        CoreTransaction booked = CoreTransactionTestData.booked(CLIENT_TRANSACTION_REF);

        CoreTransaction returned = writer.record(booked, CORRELATION_ID, false);

        assertThat(returned).isEqualTo(booked);
        assertThat(store.findByClientTransactionRef(CLIENT_TRANSACTION_REF)).contains(booked);
        assertThat(transactionCount()).isEqualTo(1);

        Map<String, Object> journalRow = jdbcTemplate.queryForMap(
                "SELECT call_name, correlation_id, operation_id, result_status "
                        + "FROM simulator_call_journal");
        assertThat(journalRow.get("call_name")).isEqualTo("CORE_POST");
        assertThat(journalRow.get("correlation_id")).isEqualTo(CORRELATION_ID);
        assertThat(journalRow.get("operation_id")).isEqualTo(CLIENT_TRANSACTION_REF.toString());
        assertThat(journalRow.get("result_status")).isEqualTo("SUCCESS");
    }

    @Test
    void record_ShouldReturnStoredTransaction_WhenReferenceAlreadyExists() {
        CoreTransaction first = CoreTransactionTestData.booked(CLIENT_TRANSACTION_REF);
        CoreTransaction second = CoreTransactionTestData.booked(
                CLIENT_TRANSACTION_REF, "CORE-0000000000000002", 1_000L);
        writer.record(first, CORRELATION_ID, false);

        CoreTransaction returned = writer.record(second, CORRELATION_ID, false);

        assertThat(returned).isEqualTo(first);
        assertThat(store.findByClientTransactionRef(CLIENT_TRANSACTION_REF)).contains(first);
        assertThat(transactionCount()).isEqualTo(1);
        assertThat(journalStatuses()).containsExactlyInAnyOrder("SUCCESS", "REPLAYED");
    }

    @Test
    void record_ShouldNameFaultInReplayedEntry_WhenUnknownOutcomeIsActive() {
        CoreTransaction booked = CoreTransactionTestData.booked(CLIENT_TRANSACTION_REF);
        writer.record(booked, CORRELATION_ID, false);

        writer.record(booked, CORRELATION_ID, true);

        String detail = jdbcTemplate.queryForObject(
                "SELECT detail FROM simulator_call_journal WHERE result_status = 'REPLAYED'",
                String.class);
        assertThat(detail)
                .isEqualTo("Stored core transaction was returned (CORE_UNKNOWN_OUTCOME)");
    }

    private int transactionCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM simulator_core_transaction", Integer.class);
        return count == null ? 0 : count;
    }

    private List<String> journalStatuses() {
        return jdbcTemplate.queryForList(
                "SELECT result_status FROM simulator_call_journal WHERE call_name = 'CORE_POST'",
                String.class
        );
    }
}
