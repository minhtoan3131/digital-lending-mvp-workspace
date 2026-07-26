package com.digitalbank.lending.simulator.platform.persistence.dms;

import com.digitalbank.lending.simulator.dms.DmsObjectMetadata;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Provides persistence operations for canonical DMS object metadata.
 *
 * <p>This store converts between the DMS model and the internal JPA entity.
 * It stores metadata only; document binary content remains on the configured
 * filesystem.</p>
 */
@Component
public class DmsObjectMetadataStore {

    private final DmsObjectMetadataJpaRepository repository;

    public DmsObjectMetadataStore(DmsObjectMetadataJpaRepository repository) {
        this.repository = repository;
    }

    /**
     * Saves metadata and flushes it so database constraint failures are detected
     * inside the current storage outcome transaction.
     *
     * @param metadata canonical metadata to persist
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
