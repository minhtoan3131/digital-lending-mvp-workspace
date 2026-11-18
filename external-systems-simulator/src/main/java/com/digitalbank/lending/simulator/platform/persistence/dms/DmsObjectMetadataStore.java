package com.digitalbank.lending.simulator.platform.persistence.dms;

import com.digitalbank.lending.simulator.dms.DmsObjectMetadata;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Saves DMS metadata through JPA. The binary stays on the filesystem.
 */
@Component
public class DmsObjectMetadataStore {

    private final DmsObjectMetadataJpaRepository repository;

    public DmsObjectMetadataStore(DmsObjectMetadataJpaRepository repository) {
        this.repository = repository;
    }

    /**
     * Flushes so constraint failures show inside the current storage transaction.
     */
    public void saveAndFlush(DmsObjectMetadata metadata) {
        repository.saveAndFlush(DmsObjectMetadataEntity.from(metadata));
    }

    public Optional<DmsObjectMetadata> findByReference(String documentReference) {
        return repository.findById(documentReference)
                .map(DmsObjectMetadataEntity::toMetadata);
    }

    public long count() {
        return repository.count();
    }
}
