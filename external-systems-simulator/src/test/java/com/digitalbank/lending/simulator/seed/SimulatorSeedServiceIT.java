package com.digitalbank.lending.simulator.seed;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import com.digitalbank.lending.simulator.testsupport.SimulatorFixedClockTestConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

import java.time.Clock;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the Simulator seed foundation service.
 *
 * <p>These tests prove that the seed service can create the base seed record,
 * skip the same seed when it already exists, and use the configured
 * {@link Clock} for the applied time.
 *
 * <p>The tests use the technical table {@code simulator_seed_record}. This
 * table is only a seed ledger. It is not provider fixture data, CRM data,
 * Core data, DMS metadata, fault profile, call journal, loan application
 * data, or Saga state.
 */
@Import(SimulatorFixedClockTestConfiguration.class)
class SimulatorSeedServiceIT extends AbstractSimulatorSpringBootIT {

    @Autowired
    private SimulatorSeedService seedService;

    /**
     * Checks that the first seed run creates the base seed record.
     */
    @Test
    void seedService_ShouldCreateBaseSeedRecord_WhenSeedRunsFirstTime() {
        SimulatorSeedResult result = seedService.seed();

        Long recordCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM simulator_seed_record
                WHERE seed_name = ?
                """,
                Long.class,
                SimulatorSeedService.BASE_SEED_NAME
        );

        assertThat(result.insertedRecords()).isEqualTo(1);
        assertThat(result.skippedRecords()).isZero();
        assertThat(recordCount).isEqualTo(1L);
    }

    /**
     * Checks that running the same seed twice does not create duplicates.
     */
    @Test
    void seedService_ShouldSkipBaseSeedRecord_WhenSeedRunsMoreThanOnce() {
        SimulatorSeedResult firstResult = seedService.seed();
        SimulatorSeedResult secondResult = seedService.seed();

        Long recordCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM simulator_seed_record
                WHERE seed_name = ?
                """,
                Long.class,
                SimulatorSeedService.BASE_SEED_NAME
        );

        assertThat(firstResult.insertedRecords()).isEqualTo(1);
        assertThat(firstResult.skippedRecords()).isZero();

        assertThat(secondResult.insertedRecords()).isZero();
        assertThat(secondResult.skippedRecords()).isEqualTo(1);

        assertThat(recordCount).isEqualTo(1L);
    }

    /**
     * Checks that the seed service uses the configured clock.
     */
    @Test
    void seedService_ShouldUseConfiguredClock_WhenSeedRecordIsCreated() {
        seedService.seed();

        Instant appliedAt = jdbcTemplate.queryForObject(
                """
                SELECT applied_at
                FROM simulator_seed_record
                WHERE seed_name = ?
                """,
                Instant.class,
                SimulatorSeedService.BASE_SEED_NAME
        );

        assertThat(appliedAt).isEqualTo(SimulatorFixedClockTestConfiguration.FIXED_NOW);
    }
}