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
 * Runs one admin command at startup, read from
 * {@code digital-lending.simulator.admin.command}. A blank command does nothing.
 *
 * <p>Commands: {@code seed}; {@code profile} with {@code --profile-command} show, set or reset;
 * {@code journal} with {@code --journal-command} list or reset. The journal list accepts at most
 * one filter: correlation ID or operation ID.</p>
 *
 * <p>It controls only technical Simulator state. It has no HTTP API and does not make providers
 * fail by itself.</p>
 */
@Component
class SimulatorAdminCommandRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SimulatorAdminCommandRunner.class);

    private final SimulatorSeedService seedService;
    private final SimulatorFaultProfileService faultProfileService;
    private final SimulatorCallJournalService callJournalService;
    private final String command;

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

    private void runSeed() {
        SimulatorSeedResult result = seedService.seed();
        log.info(
                "Simulator seed completed. insertedRecords={} skippedRecords={}",
                result.insertedRecords(),
                result.skippedRecords()
        );
    }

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
     * Deletes only the call journal. Other Simulator state is not reset.
     */
    private void resetJournal() {
        SimulatorCallJournalResetResult result = callJournalService.reset();

        System.out.println("journalCommand=reset");
        System.out.printf("deletedRecords=%d%n", result.deletedRecords());

        log.info("Simulator call journal reset. deletedRecords={}", result.deletedRecords());
    }

    /**
     * Reads an option that must exist once and must not be blank.
     */
    private String singleValue(ApplicationArguments args, String optionName) {
        var values = args.getOptionValues(optionName);
        if (values == null || values.size() != 1 || values.getFirst().isBlank()) {
            throw new IllegalArgumentException(optionName + " must have one value");
        }

        return values.getFirst();
    }

    /**
     * Parses a UUID option. The error message includes the option name.
     */
    private UUID parseUuid(String value, String optionName) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(optionName + " must be a valid UUID");
        }
    }
}