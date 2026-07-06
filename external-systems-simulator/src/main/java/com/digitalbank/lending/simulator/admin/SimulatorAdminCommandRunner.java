package com.digitalbank.lending.simulator.admin;

import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileService;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileState;
import com.digitalbank.lending.simulator.fault.SimulatorFaultProfileUpdateResult;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalEntry;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalResetResult;
import com.digitalbank.lending.simulator.journal.SimulatorCallJournalService;
import com.digitalbank.lending.simulator.seed.SimulatorSeedResult;
import com.digitalbank.lending.simulator.seed.SimulatorSeedService;
import java.util.List;
import java.util.UUID;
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
 * applying seed data, managing the active fault profile, and reading or
 * resetting the call journal.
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
 *     <li>{@code journal}</li>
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
 * <p>The {@code journal} command requires an additional
 * {@code --journal-command} argument. Supported journal commands are:
 *
 * <ul>
 *     <li>{@code list}</li>
 *     <li>{@code reset}</li>
 * </ul>
 *
 * <p>The journal list command can list all records, list by correlation ID, or
 * list by provider operation ID. Only one journal filter is allowed at a time.
 *
 * <p>This runner only controls technical Simulator state. It does not expose a
 * public HTTP admin API, does not create provider behavior, and does not make
 * providers return fault responses by itself.
 */
@Component
class SimulatorAdminCommandRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SimulatorAdminCommandRunner.class);

    private final SimulatorSeedService seedService;
    private final SimulatorFaultProfileService faultProfileService;
    private final SimulatorCallJournalService callJournalService;
    private final String command;

    /**
     * Creates the admin command runner.
     *
     * @param seedService the service used to apply Simulator seed data
     * @param faultProfileService the service used to manage the active fault profile
     * @param callJournalService the service used to read and reset the call journal
     * @param command the configured admin command
     */
    SimulatorAdminCommandRunner(
            SimulatorSeedService seedService,
            SimulatorFaultProfileService faultProfileService,
            SimulatorCallJournalService callJournalService,
            @Value("${digital-lending.simulator.admin.command:}") String command
    ) {
        this.seedService = seedService;
        this.faultProfileService = faultProfileService;
        this.callJournalService = callJournalService;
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

        if ("journal".equals(command)) {
            runJournalCommand(args);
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
     * Routes the journal command to list or reset.
     *
     * @param args application startup arguments
     */
    private void runJournalCommand(ApplicationArguments args) {
        if (!args.containsOption("journal-command")) {
            throw new IllegalArgumentException("journal-command is required");
        }

        String journalCommand = singleValue(args, "journal-command");

        if ("list".equals(journalCommand)) {
            listJournal(args);
            return;
        }

        if ("reset".equals(journalCommand)) {
            resetJournal();
            return;
        }

        throw new IllegalArgumentException("Unsupported journal command");
    }

    /**
     * Lists journal entries and prints them to the command output.
     *
     * <p>The list command supports zero or one filter:
     *
     * <ul>
     *     <li>no filter: list all journal entries</li>
     *     <li>{@code --correlation-id}: list entries for one correlation ID</li>
     *     <li>{@code --operation-id}: list entries for one provider operation ID</li>
     * </ul>
     *
     * @param args application startup arguments
     */
    private void listJournal(ApplicationArguments args) {
        if (args.containsOption("correlation-id") && args.containsOption("operation-id")) {
            throw new IllegalArgumentException("Only one journal filter is allowed");
        }

        List<SimulatorCallJournalEntry> entries;

        if (args.containsOption("correlation-id")) {
            UUID correlationId = parseUuid(singleValue(args, "correlation-id"), "correlation-id");
            entries = callJournalService.listByCorrelationId(correlationId);
        } else if (args.containsOption("operation-id")) {
            entries = callJournalService.listByOperationId(singleValue(args, "operation-id"));
        } else {
            entries = callJournalService.listAll();
        }

        System.out.println("journalCommand=list");
        System.out.printf("recordCount=%d%n", entries.size());

        for (SimulatorCallJournalEntry entry : entries) {
            System.out.printf(
                    "entry id=%s callName=%s correlationId=%s operationId=%s resultStatus=%s recordedAt=%s detail=%s%n",
                    entry.id(),
                    entry.callName(),
                    entry.correlationId(),
                    entry.operationId(),
                    entry.resultStatus(),
                    entry.recordedAt(),
                    entry.detail()
            );
        }

        log.info("Simulator call journal listed. recordCount={}", entries.size());
    }

    /**
     * Deletes all call journal entries and prints the result.
     *
     * <p>This resets only the call journal. It does not reset seed data, fault
     * profile state, provider state, Saga state, Outbox records, or DLQ records.
     */
    private void resetJournal() {
        SimulatorCallJournalResetResult result = callJournalService.reset();

        System.out.println("journalCommand=reset");
        System.out.printf("deletedRecords=%d%n", result.deletedRecords());

        log.info("Simulator call journal reset. deletedRecords={}", result.deletedRecords());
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
        if (values == null || values.size() != 1 || values.getFirst().isBlank()) {
            throw new IllegalArgumentException(optionName + " must have one value");
        }

        return values.getFirst();
    }

    /**
     * Parses a UUID option value.
     *
     * @param value the raw option value
     * @param optionName the option name used in the error message
     * @return the parsed UUID
     * @throws IllegalArgumentException when the value is not a valid UUID
     */
    private UUID parseUuid(String value, String optionName) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(optionName + " must be a valid UUID");
        }
    }
}