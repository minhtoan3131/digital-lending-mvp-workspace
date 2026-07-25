package com.digitalbank.lending.simulator.platform.persistence.dms;

import com.digitalbank.lending.simulator.dms.DmsObjectMetadata;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriteCommand;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalWriter;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Commits DMS metadata and its success journal entry as one database outcome.
 *
 * <p>If either database write fails, the transaction rolls both writes back.
 * The caller can then clean up the final binary file before reporting failure.</p>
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
