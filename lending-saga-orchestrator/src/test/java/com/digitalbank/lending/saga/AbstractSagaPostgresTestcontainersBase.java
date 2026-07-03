package com.digitalbank.lending.saga;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base class for Saga integration tests that need PostgreSQL.
 *
 * <p>This class uses the Singleton Container Pattern. The PostgreSQL
 * Testcontainer is declared as {@code static} and is started in a static
 * block. This means the container is started only once in the test JVM and
 * is shared by all test classes that extend this base class.
 *
 * <p>This keeps the integration test suite faster than starting a new
 * PostgreSQL container for each test class.
 *
 * <p>Spring Boot uses {@link ServiceConnection} to connect the test
 * application context to this PostgreSQL container.
 *
 * <p>The class also exposes {@link JdbcTemplate} for database assertions,
 * test setup, and database cleanup.
 *
 * <p>The cleanup hook truncates configured tables before each test.
 * The table list is empty in the persistence foundation phase because
 * no real business tables are used yet.
 */
public abstract class AbstractSagaPostgresTestcontainersBase {

    /**
     * Tables that should be cleaned before each test.
     *
     * <p>Keep this list empty until a test needs shared database cleanup.
     * Do not include Flyway metadata tables.
     */
    private static final List<String> TABLES_TO_CLEAN = List.of(

    );

    /**
     * Shared PostgreSQL container for Saga integration tests.
     *
     * <p>This field is static on purpose. It makes all child test classes
     * use the same container instance during one JVM test run.
     */
    @ServiceConnection
    protected static PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:15-alpine"));

    /**
     * Starts the shared PostgreSQL container once when this class is loaded.
     *
     * <p>The JVM executes this static block only once. This is the core of
     * the Singleton Container Pattern used by this test base class.
     */
    static {
        postgres.start();
    }

    /**
     * JDBC helper used by tests to query or update the test database.
     */
    @Autowired
    protected JdbcTemplate jdbcTemplate;

    /**
     * Cleans configured database tables before each test.
     *
     * <p>This keeps integration tests isolated when they write shared
     * database state.
     *
     * <p>The cleanup uses {@code TRUNCATE ... RESTART IDENTITY CASCADE}
     * because it is faster and simpler than deleting rows through JPA.
     * It also handles foreign key dependencies between configured tables.
     */
    @BeforeEach
    protected void cleanDatabase() {
        if (!TABLES_TO_CLEAN.isEmpty()) {
            String joinedTables = String.join(", ", TABLES_TO_CLEAN);
            String truncateSql = String.format("TRUNCATE TABLE %s RESTART IDENTITY CASCADE", joinedTables);
            jdbcTemplate.execute(truncateSql);
        }
    }
}