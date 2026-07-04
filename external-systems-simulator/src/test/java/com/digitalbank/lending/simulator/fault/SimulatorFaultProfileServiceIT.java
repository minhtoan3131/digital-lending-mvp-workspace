package com.digitalbank.lending.simulator.fault;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.simulator.AbstractSimulatorSpringBootIT;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import com.digitalbank.lending.simulator.testsupport.SimulatorFixedClockTestConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

/**
 * Tests {@link SimulatorFaultProfileService}.
 *
 * <p>These tests verify the service behavior for showing, setting, resetting,
 * validating, and persisting the active Simulator fault profile.
 *
 * <p>The tests use the real Spring context, PostgreSQL, Flyway migration, JPA
 * repository, persistence store, and service transaction boundary.
 *
 * <p>These tests only verify fault profile state management. They do not verify
 * provider endpoints, provider error responses, fault decision logic, fault
 * sequence handling, or call journal behavior.
 */
@Import(SimulatorFixedClockTestConfiguration.class)
class SimulatorFaultProfileServiceIT extends AbstractSimulatorSpringBootIT {

    @Autowired
    private SimulatorFaultProfileService service;


    /**
     * Verifies that the service shows the default active profile.
     */
    @Test
    void faultProfileService_ShouldShowDefaultProfile_WhenNoFaultProfileIsActive() {
        SimulatorFaultProfileState state = service.show();

        assertThat(state.activeProfile()).isEqualTo(SimulatorFaultProfile.NONE);
        assertThat(state.description()).isEqualTo("No simulator fault profile is active.");
        assertThat(state.updatedAt()).isNotNull();
    }

    /**
     * Verifies that the service can set a supported active profile.
     */
    @Test
    void faultProfileService_ShouldSetActiveProfile_WhenProfileIsSupported() {
        SimulatorFaultProfileUpdateResult result = service.set("CRM_UNAVAILABLE");

        SimulatorFaultProfileState state = service.show();

        assertThat(result.activeProfile()).isEqualTo(SimulatorFaultProfile.CRM_UNAVAILABLE);
        assertThat(result.changed()).isTrue();

        assertThat(state.activeProfile()).isEqualTo(SimulatorFaultProfile.CRM_UNAVAILABLE);
        assertThat(state.description()).isEqualTo("CRM is unavailable.");
        assertThat(state.updatedAt()).isEqualTo(SimulatorFixedClockTestConfiguration.FIXED_NOW);
    }

    /**
     * Verifies that setting the already active profile is idempotent.
     */
    @Test
    void faultProfileService_ShouldReturnUnchanged_WhenSameProfileIsAlreadyActive() {
        SimulatorFaultProfileUpdateResult firstResult = service.set("CRM_UNAVAILABLE");
        SimulatorFaultProfileUpdateResult secondResult = service.set("CRM_UNAVAILABLE");

        assertThat(firstResult.changed()).isTrue();
        assertThat(secondResult.changed()).isFalse();

        SimulatorFaultProfileState state = service.show();
        assertThat(state.activeProfile()).isEqualTo(SimulatorFaultProfile.CRM_UNAVAILABLE);
    }

    /**
     * Verifies that reset changes the active profile back to NONE.
     */
    @Test
    void faultProfileService_ShouldResetActiveProfile_WhenProfileIsActive() {
        service.set("CRM_UNAVAILABLE");

        SimulatorFaultProfileUpdateResult result = service.reset();

        SimulatorFaultProfileState state = service.show();

        assertThat(result.activeProfile()).isEqualTo(SimulatorFaultProfile.NONE);
        assertThat(result.changed()).isTrue();

        assertThat(state.activeProfile()).isEqualTo(SimulatorFaultProfile.NONE);
        assertThat(state.description()).isEqualTo("No simulator fault profile is active.");
        assertThat(state.updatedAt()).isEqualTo(SimulatorFixedClockTestConfiguration.FIXED_NOW);
    }

    /**
     * Verifies that unsupported profile names are rejected.
     */
    @Test
    void faultProfileService_ShouldRejectProfile_WhenProfileIsUnsupported() {
        assertThatThrownBy(() -> service.set("UNKNOWN_PROFILE"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unsupported fault profile");
    }

    /**
     * Verifies that the active profile is persisted in the database.
     */
    @Test
    void faultProfileService_ShouldPersistActiveProfile_WhenProfileIsChanged() {
        service.set("CORE_UNKNOWN_OUTCOME");

        String activeProfile = jdbcTemplate.queryForObject(
                """
                SELECT active_profile
                FROM simulator_fault_profile
                WHERE profile_key = 'ACTIVE'
                """,
                String.class
        );

        assertThat(activeProfile).isEqualTo("CORE_UNKNOWN_OUTCOME");
    }

}