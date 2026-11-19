package com.digitalbank.lending.simulator.platform.persistence.fee;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.fee.FeeOperationOutcome;
import com.digitalbank.lending.simulator.fee.FeeOperationOutcomeTestData;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Protects the rule that each fee operation ID has one stored result, and that every call is
 * counted in the journal.
 */
class FeeOperationOutcomeWriterIT extends AbstractSimulatorSpringBootIT {

    private static final UUID FEE_OPERATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID CORRELATION_ID =
            UUID.fromString("44444444-4444-4444-8444-444444444444");

    @Autowired
    private FeeOperationOutcomeWriter writer;

    @Autowired
    private FeeOperationStore store;

    @Test
    void record_ShouldStoreOutcomeAndJournalSuccess_WhenFeeOperationIsNew() {
        FeeOperationOutcome collected = FeeOperationOutcomeTestData.collected(FEE_OPERATION_ID);

        FeeOperationOutcome returned = writer.record(collected, CORRELATION_ID);

        assertThat(returned).isEqualTo(collected);
        assertThat(store.findByFeeOperationId(FEE_OPERATION_ID)).contains(collected);
        assertThat(operationCount()).isEqualTo(1);

        Map<String, Object> journalRow = jdbcTemplate.queryForMap(
                "SELECT call_name, correlation_id, operation_id, result_status "
                        + "FROM simulator_call_journal");
        assertThat(journalRow.get("call_name")).isEqualTo("FEE_COLLECT");
        assertThat(journalRow.get("correlation_id")).isEqualTo(CORRELATION_ID);
        assertThat(journalRow.get("operation_id")).isEqualTo(FEE_OPERATION_ID.toString());
        assertThat(journalRow.get("result_status")).isEqualTo("SUCCESS");
    }

    @Test
    void record_ShouldJournalBusinessRejected_WhenFeeIsDeclined() {
        FeeOperationOutcome declined = FeeOperationOutcomeTestData.declined(FEE_OPERATION_ID);

        writer.record(declined, CORRELATION_ID);

        assertThat(store.findByFeeOperationId(FEE_OPERATION_ID)).contains(declined);
        assertThat(journalStatuses()).containsExactly("BUSINESS_REJECTED");
    }

    @Test
    void record_ShouldReturnStoredOutcome_WhenFeeOperationAlreadyExists() {
        FeeOperationOutcome first = FeeOperationOutcomeTestData.collected(FEE_OPERATION_ID);
        FeeOperationOutcome second = FeeOperationOutcomeTestData.declined(FEE_OPERATION_ID);
        writer.record(first, CORRELATION_ID);

        FeeOperationOutcome returned = writer.record(second, CORRELATION_ID);

        assertThat(returned).isEqualTo(first);
        assertThat(store.findByFeeOperationId(FEE_OPERATION_ID)).contains(first);
        assertThat(operationCount()).isEqualTo(1);
        assertThat(journalStatuses()).containsExactlyInAnyOrder("SUCCESS", "REPLAYED");
    }

    private int operationCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM simulator_fee_operation", Integer.class);
        return count == null ? 0 : count;
    }

    private List<String> journalStatuses() {
        return jdbcTemplate.queryForList(
                "SELECT result_status FROM simulator_call_journal WHERE call_name = 'FEE_COLLECT'",
                String.class
        );
    }
}
