package com.digitalbank.lending.simulator;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;


public abstract class AbstractSimulatorPostgresTestcontainersBase {

    private static final List<String> TABLES_TO_CLEAN = List.of(
            "simulator_fee_operation",
            "simulator_core_transaction",
            "simulator_dms_object",
            "simulator_call_journal",
            "simulator_seed_record",
            "simulator_persistence_probe"
    );

    @ServiceConnection
    protected static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("postgres:16-alpine")
    );

    static {
        postgres.start();
    }

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @BeforeEach
    protected void cleanDatabase() {
        if (!TABLES_TO_CLEAN.isEmpty()) {
            String joinedTables = String.join(", ", TABLES_TO_CLEAN);
            String truncateSql = "TRUNCATE TABLE " + joinedTables + " RESTART IDENTITY CASCADE";
            jdbcTemplate.execute(truncateSql);
        }

        jdbcTemplate.update(
                """
                UPDATE simulator_fault_profile
                SET active_profile = 'NONE',
                    description = 'No simulator fault profile is active.',
                    updated_at = CURRENT_TIMESTAMP
                WHERE profile_key = 'ACTIVE'
                """
        );
    }
}
