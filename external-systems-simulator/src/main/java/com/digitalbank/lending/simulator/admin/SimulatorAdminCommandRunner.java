package com.digitalbank.lending.simulator.admin;

import com.digitalbank.lending.simulator.seed.SimulatorSeedResult;
import com.digitalbank.lending.simulator.seed.SimulatorSeedService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Runs a Simulator admin command when the application starts.
 *
 * <p>This runner reads the admin command from
 * {@code digital-lending.simulator.admin.command}. If the value is blank, the
 * runner does nothing and the application starts normally.
 *
 * <p>In the seed foundation phase, the only supported command is
 * {@code seed}. The seed command calls {@link SimulatorSeedService} and logs
 * how many seed records were inserted or skipped.
 *
 * <p>This class is a local/test administration entry point. It does not expose
 * an HTTP admin endpoint and it must not be called by BFF or Saga.
 *
 * <p>This runner does not create provider fixture data, CRM data, Core data,
 * DMS metadata, fault profiles, call journal records, loan application data,
 * or Saga state.
 */
@Component
class SimulatorAdminCommandRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SimulatorAdminCommandRunner.class);

    private final SimulatorSeedService seedService;
    private final String command;

    /**
     * Creates the Simulator admin command runner.
     *
     * @param seedService the seed service used by the seed command
     * @param command the configured admin command
     */
    SimulatorAdminCommandRunner(
            SimulatorSeedService seedService,
            @Value("${digital-lending.simulator.admin.command:}") String command
    ) {
        this.seedService = seedService;
        this.command = command;
    }

    /**
     * Runs the configured admin command.
     *
     * <p>If no command is configured, this method returns without doing any
     * work.
     *
     * <p>If the command is {@code seed}, this method runs the Simulator seed
     * foundation and logs the result.
     *
     * <p>If the command is unknown, this method throws an error so the caller
     * can detect the invalid command.
     *
     * @param args the application arguments
     */
    @Override
    public void run(ApplicationArguments args) {
        if (command == null || command.isBlank()) {
            return;
        }

        if ("seed".equals(command)) {
            SimulatorSeedResult result = seedService.seed();
            log.info(
                    "Simulator seed completed. insertedRecords={} skippedRecords={}",
                    result.insertedRecords(),
                    result.skippedRecords()
            );
            return;
        }

        throw new IllegalArgumentException("Unsupported simulator admin command");
    }
}