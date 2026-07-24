package com.digitalbank.lending.simulator.platform.persistence.dms;

import org.springframework.data.jpa.repository.JpaRepository;

interface DmsObjectMetadataJpaRepository
        extends JpaRepository<DmsObjectMetadataEntity, String> {
}
