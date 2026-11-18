package com.digitalbank.lending.simulator.platform.persistence.dms;

import com.digitalbank.lending.simulator.dms.DmsObjectMetadata;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Commits DMS metadata and its success journal entry in one transaction. If a write or the
 * commit fails, both roll back, and the caller can delete the promoted binary.
 *
 * <p>It is a separate bean on purpose. Calls must go through the Spring proxy, so the commit
 * finishes before {@link #write(DmsObjectMetadata, UUID)} returns. A call through {@code this}
 * would skip the proxy.</p>
 */
@Service
public class DmsStoredOutcomeWriter {

    private final DmsObjectMetadataStore metadataStore;
    private final SimulatorCallJournalWriter journalWriter;

    public DmsStoredOutcomeWriter(
            DmsObjectMetadataStore metadataStore,
            SimulatorCallJournalWriter journalWriter
    ) {
        this.metadataStore = metadataStore;
        this.journalWriter = journalWriter;
    }

    @Transactional
    public void write(
            DmsObjectMetadata metadata,
            UUID correlationId
    ) {
        metadataStore.saveAndFlush(metadata);

        journalWriter.record(new SimulatorCallJournalWriteCommand(
                "DMS_UPLOAD",
                correlationId,
                metadata.documentReference(),
                "SUCCESS",
                null
        ));
    }
}
