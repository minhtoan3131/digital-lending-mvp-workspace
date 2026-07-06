package com.digitalbank.lending.simulator.admin;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfile;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileState;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileUpdateResult;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalResetResult;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalService;
import com.digitalbank.lending.simulator.seed.SimulatorSeedResult;
import com.digitalbank.lending.simulator.seed.SimulatorSeedService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

/**
 * Tests {@link SimulatorAdminCommandRunner}.
 *
 * <p>These tests verify how the runner routes Simulator admin commands when
 * the application starts.
 *
 * <p>The runner must do nothing when the configured command is blank, run the
 * seed service for the {@code seed} command, route profile commands to show,
 * set, or reset the active fault profile, and route journal commands to list
 * or reset the call journal.
 *
 * <p>These tests do not start the Spring context and do not touch the
 * database. They only verify command routing and validation behavior.
 */
class SimulatorAdminCommandRunnerTest {

    /**
     * Verifies that a blank admin command does not call any admin service.
     */
    @Test
    void adminCommandRunner_ShouldDoNothing_WhenCommandIsBlank() {
        SimulatorSeedService seedService = mock(SimulatorSeedService.class);
        SimulatorFaultProfileService faultProfileService = mock(SimulatorFaultProfileService.class);
        SimulatorCallJournalService callJournalService = mock(SimulatorCallJournalService.class);
        SimulatorAdminCommandRunner runner = new SimulatorAdminCommandRunner(
                seedService,
                faultProfileService,
                callJournalService,
                ""
        );

        runner.run(new DefaultApplicationArguments());

        then(seedService).shouldHaveNoInteractions();
        then(faultProfileService).shouldHaveNoInteractions();
        then(callJournalService).shouldHaveNoInteractions();
    }

    /**
     * Verifies that the seed command calls the seed service.
     */
    @Test
    void adminCommandRunner_ShouldRunSeedCommand_WhenCommandIsSeed() {
        SimulatorSeedService seedService = mock(SimulatorSeedService.class);
        SimulatorFaultProfileService faultProfileService = mock(SimulatorFaultProfileService.class);
        SimulatorCallJournalService callJournalService = mock(SimulatorCallJournalService.class);
        given(seedService.seed()).willReturn(new SimulatorSeedResult(1, 0));

        SimulatorAdminCommandRunner runner = new SimulatorAdminCommandRunner(
                seedService,
                faultProfileService,
                callJournalService,
                "seed"
        );

        runner.run(new DefaultApplicationArguments());

        then(seedService).should().seed();
        then(faultProfileService).shouldHaveNoInteractions();
        then(callJournalService).shouldHaveNoInteractions();
    }

    /**
     * Verifies that profile show calls the fault profile service.
     */
    @Test
    void adminCommandRunner_ShouldRunProfileShowCommand_WhenProfileCommandIsShow() {
        SimulatorSeedService seedService = mock(SimulatorSeedService.class);
        SimulatorFaultProfileService faultProfileService = mock(SimulatorFaultProfileService.class);
        SimulatorCallJournalService callJournalService = mock(SimulatorCallJournalService.class);
        given(faultProfileService.show()).willReturn(new SimulatorFaultProfileState(
                SimulatorFaultProfile.NONE,
                "No simulator fault profile is active.",
                Instant.parse("2026-07-04T00:00:00Z")
        ));

        SimulatorAdminCommandRunner runner = new SimulatorAdminCommandRunner(
                seedService,
                faultProfileService,
                callJournalService,
                "profile"
        );

        runner.run(new DefaultApplicationArguments("--profile-command=show"));

        then(faultProfileService).should().show();
        then(seedService).shouldHaveNoInteractions();
        then(callJournalService).shouldHaveNoInteractions();
    }

    /**
     * Verifies that profile set calls the fault profile service with the requested profile.
     */
    @Test
    void adminCommandRunner_ShouldRunProfileSetCommand_WhenProfileCommandIsSet() {
        SimulatorSeedService seedService = mock(SimulatorSeedService.class);
        SimulatorFaultProfileService faultProfileService = mock(SimulatorFaultProfileService.class);
        SimulatorCallJournalService callJournalService = mock(SimulatorCallJournalService.class);
        given(faultProfileService.set("CRM_UNAVAILABLE")).willReturn(
                new SimulatorFaultProfileUpdateResult(SimulatorFaultProfile.CRM_UNAVAILABLE, true)
        );

        SimulatorAdminCommandRunner runner = new SimulatorAdminCommandRunner(
                seedService,
                faultProfileService,
                callJournalService,
                "profile"
        );

        runner.run(new DefaultApplicationArguments(
                "--profile-command=set",
                "--profile=CRM_UNAVAILABLE"
        ));

        then(faultProfileService).should().set("CRM_UNAVAILABLE");
        then(seedService).shouldHaveNoInteractions();
        then(callJournalService).shouldHaveNoInteractions();
    }

    /**
     * Verifies that profile reset calls the fault profile service.
     */
    @Test
    void adminCommandRunner_ShouldRunProfileResetCommand_WhenProfileCommandIsReset() {
        SimulatorSeedService seedService = mock(SimulatorSeedService.class);
        SimulatorFaultProfileService faultProfileService = mock(SimulatorFaultProfileService.class);
        SimulatorCallJournalService callJournalService = mock(SimulatorCallJournalService.class);
        given(faultProfileService.reset()).willReturn(
                new SimulatorFaultProfileUpdateResult(SimulatorFaultProfile.NONE, true)
        );

        SimulatorAdminCommandRunner runner = new SimulatorAdminCommandRunner(
                seedService,
                faultProfileService,
                callJournalService,
                "profile"
        );

        runner.run(new DefaultApplicationArguments("--profile-command=reset"));

        then(faultProfileService).should().reset();
        then(seedService).shouldHaveNoInteractions();
        then(callJournalService).shouldHaveNoInteractions();
    }

    /**
     * Verifies that an unsupported top-level admin command is rejected.
     */
    @Test
    void adminCommandRunner_ShouldRejectCommand_WhenCommandIsUnsupported() {
        SimulatorSeedService seedService = mock(SimulatorSeedService.class);
        SimulatorFaultProfileService faultProfileService = mock(SimulatorFaultProfileService.class);
        SimulatorCallJournalService callJournalService = mock(SimulatorCallJournalService.class);
        SimulatorAdminCommandRunner runner = new SimulatorAdminCommandRunner(
                seedService,
                faultProfileService,
                callJournalService,
                "unknown"
        );

        assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unsupported simulator admin command");

        then(seedService).shouldHaveNoInteractions();
        then(faultProfileService).shouldHaveNoInteractions();
        then(callJournalService).shouldHaveNoInteractions();
    }

    /**
     * Verifies that an unsupported profile sub-command is rejected.
     */
    @Test
    void adminCommandRunner_ShouldRejectProfileCommand_WhenProfileCommandIsUnsupported() {
        SimulatorSeedService seedService = mock(SimulatorSeedService.class);
        SimulatorFaultProfileService faultProfileService = mock(SimulatorFaultProfileService.class);
        SimulatorCallJournalService callJournalService = mock(SimulatorCallJournalService.class);
        SimulatorAdminCommandRunner runner = new SimulatorAdminCommandRunner(
                seedService,
                faultProfileService,
                callJournalService,
                "profile"
        );

        assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments("--profile-command=unknown")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unsupported profile command");

        then(seedService).shouldHaveNoInteractions();
        then(faultProfileService).shouldHaveNoInteractions();
        then(callJournalService).shouldHaveNoInteractions();
    }

    /**
     * Verifies that journal list without filters lists all journal entries.
     */
    @Test
    void adminCommandRunner_ShouldRunJournalListCommand_WhenJournalCommandIsList() {
        SimulatorSeedService seedService = mock(SimulatorSeedService.class);
        SimulatorFaultProfileService faultProfileService = mock(SimulatorFaultProfileService.class);
        SimulatorCallJournalService callJournalService = mock(SimulatorCallJournalService.class);
        given(callJournalService.listAll()).willReturn(List.of());

        SimulatorAdminCommandRunner runner = new SimulatorAdminCommandRunner(
                seedService,
                faultProfileService,
                callJournalService,
                "journal"
        );

        runner.run(new DefaultApplicationArguments("--journal-command=list"));

        then(callJournalService).should().listAll();
        then(seedService).shouldHaveNoInteractions();
        then(faultProfileService).shouldHaveNoInteractions();
    }

    /**
     * Verifies that journal reset calls the call journal service.
     */
    @Test
    void adminCommandRunner_ShouldRunJournalResetCommand_WhenJournalCommandIsReset() {
        SimulatorSeedService seedService = mock(SimulatorSeedService.class);
        SimulatorFaultProfileService faultProfileService = mock(SimulatorFaultProfileService.class);
        SimulatorCallJournalService callJournalService = mock(SimulatorCallJournalService.class);
        given(callJournalService.reset()).willReturn(new SimulatorCallJournalResetResult(1));

        SimulatorAdminCommandRunner runner = new SimulatorAdminCommandRunner(
                seedService,
                faultProfileService,
                callJournalService,
                "journal"
        );

        runner.run(new DefaultApplicationArguments("--journal-command=reset"));

        then(callJournalService).should().reset();
        then(seedService).shouldHaveNoInteractions();
        then(faultProfileService).shouldHaveNoInteractions();
    }

    /**
     * Verifies that journal list can filter by correlation ID.
     */
    @Test
    void adminCommandRunner_ShouldRunJournalListByCorrelationIdCommand_WhenCorrelationIdFilterIsProvided() {
        SimulatorSeedService seedService = mock(SimulatorSeedService.class);
        SimulatorFaultProfileService faultProfileService = mock(SimulatorFaultProfileService.class);
        SimulatorCallJournalService callJournalService = mock(SimulatorCallJournalService.class);
        UUID correlationId = UUID.fromString("11111111-1111-4111-8111-111111111111");
        given(callJournalService.listByCorrelationId(correlationId)).willReturn(List.of());

        SimulatorAdminCommandRunner runner = new SimulatorAdminCommandRunner(
                seedService,
                faultProfileService,
                callJournalService,
                "journal"
        );

        runner.run(new DefaultApplicationArguments(
                "--journal-command=list",
                "--correlation-id=11111111-1111-4111-8111-111111111111"
        ));

        then(callJournalService).should().listByCorrelationId(correlationId);
        then(seedService).shouldHaveNoInteractions();
        then(faultProfileService).shouldHaveNoInteractions();
    }
}