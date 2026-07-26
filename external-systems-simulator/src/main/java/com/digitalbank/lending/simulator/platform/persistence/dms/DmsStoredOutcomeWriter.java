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
 * <p>If either database write or the transaction commit fails, both database
 * changes are rolled back. The calling storage coordinator can then delete the
 * already promoted final binary before reporting failure.</p>
 *
 * <p>This operation intentionally belongs to a separate Spring bean. Calls
 * must pass through the Spring transaction proxy so the transaction commit
 * completes before {@link #write(DmsObjectMetadata, UUID)} returns to the
 * storage coordinator. Moving the method into the coordinator and invoking it
 * through {@code this} would bypass that proxy boundary.</p>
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

    /**
     * Persists metadata and one {@code DMS_UPLOAD/SUCCESS} journal entry in the
     * same transaction.
     *
     * @param metadata authoritative metadata for the stored binary
     * @param correlationId correlation ID propagated from the provider request
     * @throws RuntimeException when either write or transaction commit fails
     */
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
