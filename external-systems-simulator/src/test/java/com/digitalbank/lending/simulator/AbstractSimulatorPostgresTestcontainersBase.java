package com.digitalbank.lending.simulator;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base class for Simulator integration tests that need PostgreSQL.
 *
 * <p>This class uses the Singleton Container Pattern. The PostgreSQL
 * Testcontainer is declared as {@code static} and is started in a static
 * block. This means the container is started once in the test JVM and shared
 * by all test classes that extend this base class.
 *
 * <p>Spring Boot uses {@link ServiceConnection} to connect the test
 * application context to this PostgreSQL container.
 *
 * <p>The class also exposes {@link JdbcTemplate} for database assertions,
 * test setup, and database cleanup.
 *
 * <p>The cleanup hook truncates configured technical test tables before each
 * test.
 *
 * <p>This class must not connect to {@code saga_db}, {@code keycloak_db},
 * Redis, or any provider-owned external database.
 */
public abstract class AbstractSimulatorPostgresTestcontainersBase {

    private static final List<String> TABLES_TO_CLEAN = List.of(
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
