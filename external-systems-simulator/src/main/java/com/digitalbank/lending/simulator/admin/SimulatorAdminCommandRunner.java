package com.digitalbank.lending.simulator.admin;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileState;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileUpdateResult;
import com.digitalbank.lending.simulator.seed.SimulatorSeedResult;
import com.digitalbank.lending.simulator.seed.SimulatorSeedService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Runs Simulator admin commands when the application starts.
 *
 * <p>This runner is used for local and test administration tasks, such as
 * applying seed data and managing the active fault profile.
 *
 * <p>The main command is read from
 * {@code digital-lending.simulator.admin.command}. When the command is blank,
 * the runner does nothing and the Simulator starts normally.
 *
 * <p>Supported commands:
 *
 * <ul>
 *     <li>{@code seed}</li>
 *     <li>{@code profile}</li>
 * </ul>
 *
 * <p>The {@code profile} command requires an additional
 * {@code --profile-command} argument. Supported profile commands are:
 *
 * <ul>
 *     <li>{@code show}</li>
 *     <li>{@code set}</li>
 *     <li>{@code reset}</li>
 * </ul>
 *
 * <p>This runner only controls technical Simulator state. It does not expose a
 * public HTTP admin API and does not make providers return fault responses by
 * itself.
 */
@Component
class SimulatorAdminCommandRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SimulatorAdminCommandRunner.class);

    private final SimulatorSeedService seedService;
    private final SimulatorFaultProfileService faultProfileService;
    private final String command;

    /**
     * Creates the admin command runner.
     *
     * @param seedService the service used to apply Simulator seed data
     * @param faultProfileService the service used to manage the active fault profile
     * @param command the configured admin command
     */
    SimulatorAdminCommandRunner(
            SimulatorSeedService seedService,
            SimulatorFaultProfileService faultProfileService,
            @Value("${digital-lending.simulator.admin.command:}") String command
    ) {
        this.seedService = seedService;
        this.faultProfileService = faultProfileService;
        this.command = command;
    }

    /**
     * Runs the configured admin command.
     *
     * <p>If no command is configured, this method returns without doing
     * anything.
     *
     * @param args application startup arguments
     */
    @Override
    public void run(ApplicationArguments args) {
        if (command == null || command.isBlank()) {
            return;
        }

        if ("seed".equals(command)) {
            runSeed();
            return;
        }

        if ("profile".equals(command)) {
            runProfileCommand(args);
            return;
        }

        throw new IllegalArgumentException("Unsupported simulator admin command");
    }

    /**
     * Runs the Simulator seed command.
     */
    private void runSeed() {
        SimulatorSeedResult result = seedService.seed();
        log.info(
                "Simulator seed completed. insertedRecords={} skippedRecords={}",
                result.insertedRecords(),
                result.skippedRecords()
        );
    }

    /**
     * Routes the profile command to show, set, or reset.
     *
     * @param args application startup arguments
     */
    private void runProfileCommand(ApplicationArguments args) {
        if (!args.containsOption("profile-command")) {
            throw new IllegalArgumentException("profile-command is required");
        }

        String profileCommand = singleValue(args, "profile-command");

        if ("show".equals(profileCommand)) {
            showProfile();
            return;
        }

        if ("reset".equals(profileCommand)) {
            resetProfile();
            return;
        }

        if ("set".equals(profileCommand)) {
            if (!args.containsOption("profile")) {
                throw new IllegalArgumentException("profile is required");
            }

            setProfile(singleValue(args, "profile"));
            return;
        }

        throw new IllegalArgumentException("Unsupported profile command");
    }

    /**
     * Prints the current active fault profile.
     */
    private void showProfile() {
        SimulatorFaultProfileState state = faultProfileService.show();

        System.out.println("profileCommand=show");
        System.out.printf("activeProfile=%s%n", state.activeProfile());
        System.out.printf("description=%s%n", state.description());
        System.out.printf("updatedAt=%s%n", state.updatedAt());

        log.info(
                "Simulator fault profile. activeProfile={} description={} updatedAt={}",
                state.activeProfile(),
                state.description(),
                state.updatedAt()
        );
    }

    /**
     * Sets the active fault profile and prints the result.
     *
     * @param profileName the requested fault profile name
     */
    private void setProfile(String profileName) {
        SimulatorFaultProfileUpdateResult result = faultProfileService.set(profileName);

        System.out.println("profileCommand=set");
        System.out.printf("activeProfile=%s%n", result.activeProfile());
        System.out.printf("changed=%s%n", result.changed());

        log.info(
                "Simulator fault profile set. activeProfile={} changed={}",
                result.activeProfile(),
                result.changed()
        );
    }

    /**
     * Resets the active fault profile to NONE and prints the result.
     */
    private void resetProfile() {
        SimulatorFaultProfileUpdateResult result = faultProfileService.reset();

        System.out.println("profileCommand=reset");
        System.out.printf("activeProfile=%s%n", result.activeProfile());
        System.out.printf("changed=%s%n", result.changed());

        log.info(
                "Simulator fault profile reset. activeProfile={} changed={}",
                result.activeProfile(),
                result.changed()
        );
    }

    /**
     * Reads one required option value.
     *
     * <p>The option must exist, must have exactly one value, and that value
     * must not be blank.
     *
     * @param args application startup arguments
     * @param optionName the option name to read
     * @return the single option value
     */
    private String singleValue(ApplicationArguments args, String optionName) {
        var values = args.getOptionValues(optionName);
        if (values == null || values.size() != 1 || values.get(0).isBlank()) {
            throw new IllegalArgumentException(optionName + " must have one value");
        }

        return values.getFirst();
    }
}