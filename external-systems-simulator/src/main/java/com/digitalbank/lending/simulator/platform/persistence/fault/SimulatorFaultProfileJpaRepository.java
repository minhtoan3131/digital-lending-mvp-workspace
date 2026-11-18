package com.digitalbank.lending.simulator.platform.persistence.fault;

import org.springframework.data.jpa.repository.JpaRepository;

interface SimulatorFaultProfileJpaRepository
        extends JpaRepository<SimulatorFaultProfileEntity, String> {
}
