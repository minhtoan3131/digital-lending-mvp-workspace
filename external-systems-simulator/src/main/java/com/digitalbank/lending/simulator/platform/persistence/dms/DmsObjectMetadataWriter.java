package com.digitalbank.lending.simulator.platform.persistence.dms;

import com.digitalbank.lending.simulator.dms.DmsObjectMetadata;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DmsObjectMetadataWriter {

    private final DmsObjectMetadataStore store;

    public DmsObjectMetadataWriter(DmsObjectMetadataStore store) {
        this.store = store;
    }

    @Transactional
    public void write(DmsObjectMetadata metadata) {
        store.saveAndFlush(metadata);
    }
}
