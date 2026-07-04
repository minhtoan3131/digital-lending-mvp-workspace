package com.digitalbank.lending.simulator.platform.persistence.fault;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * JPA repository for Simulator fault profile state.
 */
interface SimulatorFaultProfileJpaRepository
        extends JpaRepository<SimulatorFaultProfileEntity, String> {
}
