package com.digitalbank.lending.simulator.journal;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.testsupport.SimulatorFixedClockTestConfiguration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

/**
 * Integration tests for Simulator call journal service and writer behavior.
 *
 * <p>These tests verify that call journal entries can be written, queried, reset,
 * and sanitized through the real Spring application context and persistence
 * layer.
 *
 * <p>The fixed clock configuration is imported so recorded timestamps are stable
 * and easy to assert in tests.
 *
 * <p>These tests only verify the call journal foundation. They do not create
 * provider endpoints, do not execute provider behavior, and do not prove
 * scenario-level outbound call counts.
 */
@Import(SimulatorFixedClockTestConfiguration.class)
class SimulatorCallJournalServiceIT extends AbstractSimulatorSpringBootIT {

    private static final UUID CORRELATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");

    @Autowired
    private SimulatorCallJournalWriter writer;

    @Autowired
    private SimulatorCallJournalService service;

    /**
     * Verifies that a valid write command is persisted as one journal entry.
     */
    @Test
    void callJournalWriter_ShouldPersistJournalEntry_WhenCommandIsValid() {
        SimulatorCallJournalEntry entry = writer.record(new SimulatorCallJournalWriteCommand(
                "CRM_GET",
                CORRELATION_ID,
                "crm-operation-001",
                "SUCCESS",
                "Technical probe"
        ));

        List<SimulatorCallJournalEntry> entries = service.listAll();

        assertThat(entry.id()).isNotNull();
        assertThat(entry.callName()).isEqualTo("CRM_GET");
        assertThat(entry.correlationId()).isEqualTo(CORRELATION_ID);
        assertThat(entry.operationId()).isEqualTo("crm-operation-001");
        assertThat(entry.resultStatus()).isEqualTo("SUCCESS");
        assertThat(entry.detail()).isEqualTo("Technical probe");
        assertThat(entry.recordedAt()).isEqualTo(SimulatorFixedClockTestConfiguration.FIXED_NOW);

        assertThat(entries).hasSize(1);
    }

    /**
     * Verifies that journal entries can be filtered by correlation ID.
     */
    @Test
    void callJournalService_ShouldListEntriesByCorrelationId() {
        writer.record(new SimulatorCallJournalWriteCommand(
                "CRM_GET",
                CORRELATION_ID,
                "crm-operation-001",
                "SUCCESS",
                "First call"
        ));

        writer.record(new SimulatorCallJournalWriteCommand(
                "CORE_BALANCE_GET",
                UUID.fromString("22222222-2222-4222-8222-222222222222"),
                "core-balance-operation-001",
                "SUCCESS",
                "Second call"
        ));

        List<SimulatorCallJournalEntry> entries = service.listByCorrelationId(CORRELATION_ID);

        assertThat(entries)
                .extracting(SimulatorCallJournalEntry::callName)
                .containsExactly("CRM_GET");
    }

    /**
     * Verifies that journal entries can be filtered by provider operation ID.
     */
    @Test
    void callJournalService_ShouldListEntriesByOperationId() {
        writer.record(new SimulatorCallJournalWriteCommand(
                "CORE_POST",
                CORRELATION_ID,
                "core-operation-001",
                "UNKNOWN",
                "Core outcome is unknown"
        ));

        List<SimulatorCallJournalEntry> entries = service.listByOperationId("core-operation-001");

        assertThat(entries)
                .extracting(SimulatorCallJournalEntry::callName)
                .containsExactly("CORE_POST");
    }

    /**
     * Verifies that journal reset deletes existing entries and reports the
     * number of deleted records.
     */
    @Test
    void callJournalService_ShouldResetJournal_WhenEntriesExist() {
        writer.record(new SimulatorCallJournalWriteCommand(
                "CRM_GET",
                CORRELATION_ID,
                "crm-operation-001",
                "SUCCESS",
                "Technical probe"
        ));

        SimulatorCallJournalResetResult result = service.reset();

        assertThat(result.deletedRecords()).isEqualTo(1);
        assertThat(service.listAll()).isEmpty();
    }

    /**
     * Verifies that sensitive values are sanitized before journal detail is
     * stored.
     */
    @Test
    void callJournalWriter_ShouldSanitizeSensitiveDetail_WhenDetailContainsSecret() {
        writer.record(new SimulatorCallJournalWriteCommand(
                "CRM_GET",
                CORRELATION_ID,
                "crm-operation-001",
                "FAILED",
                "Authorization: Bearer eyJhbGciOi secret password=my-password"
        ));

        SimulatorCallJournalEntry entry = service.listAll().get(0);

        assertThat(entry.detail()).doesNotContain("eyJhbGciOi");
        assertThat(entry.detail()).doesNotContain("my-password");
        assertThat(entry.detail()).contains("Bearer ***");
        assertThat(entry.detail()).contains("password=***");
    }
}