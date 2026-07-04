package com.digitalbank.lending.simulator.admin;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;

import com.digitalbank.lending.simulator.seed.SimulatorSeedResult;
import com.digitalbank.lending.simulator.seed.SimulatorSeedService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

/**
 * Tests {@link SimulatorAdminCommandRunner}.
 *
 * <p>These tests verify how the runner handles the configured Simulator admin
 * command when the application starts.
 *
 * <p>The runner must do nothing when the command is blank, run the seed
 * service when the command is {@code seed}, and reject unsupported commands.
 *
 * <p>These tests do not start the Spring context and do not touch the
 * database. They only check the command routing behavior.
 */
class SimulatorAdminCommandRunnerTest {

    /**
     * Verifies that a blank command does not call the seed service.
     */
    @Test
    void adminCommandRunner_ShouldDoNothing_WhenCommandIsBlank() {
        SimulatorSeedService seedService = mock(SimulatorSeedService.class);
        SimulatorAdminCommandRunner runner = new SimulatorAdminCommandRunner(seedService, "");

        runner.run(new DefaultApplicationArguments());

        then(seedService).shouldHaveNoInteractions();
    }

    /**
     * Verifies that the {@code seed} command calls the seed service.
     */
    @Test
    void adminCommandRunner_ShouldRunSeedCommand_WhenCommandIsSeed() {
        SimulatorSeedService seedService = mock(SimulatorSeedService.class);
        given(seedService.seed()).willReturn(new SimulatorSeedResult(1, 0));

        SimulatorAdminCommandRunner runner = new SimulatorAdminCommandRunner(seedService, "seed");

        runner.run(new DefaultApplicationArguments());

        then(seedService).should().seed();
    }

    /**
     * Verifies that an unsupported command fails fast.
     */
    @Test
    void adminCommandRunner_ShouldRejectCommand_WhenCommandIsUnsupported() {
        SimulatorSeedService seedService = mock(SimulatorSeedService.class);
        SimulatorAdminCommandRunner runner = new SimulatorAdminCommandRunner(seedService, "unknown");

        assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unsupported simulator admin command");

        then(seedService).shouldHaveNoInteractions();
    }
}