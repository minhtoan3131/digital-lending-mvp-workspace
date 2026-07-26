package com.digitalbank.lending.simulator.platform.persistence.dms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willThrow;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.dms.DmsDocumentType;
import com.digitalbank.lending.simulator.dms.DmsObjectMetadata;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class DmsStoredOutcomeWriterIT extends AbstractSimulatorSpringBootIT {

    private static final UUID CORRELATION_ID =
            UUID.fromString("11111111-1111-4111-8111-111111111111");

    @MockitoBean
    private SimulatorCallJournalWriter journalWriter;

    @Autowired
    private DmsStoredOutcomeWriter outcomeWriter;

    @Autowired
    private DmsObjectMetadataStore metadataStore;

    /**
     * Protects the rule that metadata and the success journal entry form one
     * database outcome and must roll back together.
     */
    @Test
    void write_ShouldRollbackMetadata_WhenJournalWriteFails() {
        willThrow(new DataIntegrityViolationException("forced journal failure"))
                .given(journalWriter)
                .record(any());

        assertThatThrownBy(() -> outcomeWriter.write(
                metadata(),
                CORRELATION_ID
        )).isInstanceOf(DataIntegrityViolationException.class);

        assertThat(metadataStore.count()).isZero();
    }

    private static DmsObjectMetadata metadata() {
        return new DmsObjectMetadata(
                "DMS-OBJ-journal-rollback",
                "CIF000001",
                DmsDocumentType.INCOME_PROOF,
                "income.pdf",
                "application/pdf",
                5,
                "2cf24dba5fb0a30e26e83b2ac5b9e29e"
                        + "1b161e5c1fa7425e73043362938b9824",
                "objects/DMS-OBJ-journal-rollback.bin",
                Instant.parse("2026-07-17T00:00:00Z")
        );
    }
}
