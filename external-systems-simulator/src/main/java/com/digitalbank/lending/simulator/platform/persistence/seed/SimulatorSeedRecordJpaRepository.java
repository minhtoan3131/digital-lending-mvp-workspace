package com.digitalbank.lending.simulator.platform.persistence.seed;

import org.springframework.data.jpa.repository.JpaRepository;

interface SimulatorSeedRecordJpaRepository
        extends JpaRepository<SimulatorSeedRecordEntity, String> {
}