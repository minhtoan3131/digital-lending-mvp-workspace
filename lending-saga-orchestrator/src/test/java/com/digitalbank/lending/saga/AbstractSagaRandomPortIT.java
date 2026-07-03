package com.digitalbank.lending.saga;

import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Base class for Saga integration tests that need a real HTTP server.
 *
 * <p>This class starts the Saga application on a random local port with the
 * {@code test} profile.
 *
 * <p>It also inherits the PostgreSQL Testcontainers setup from
 * {@link AbstractSagaPostgresTestcontainersBase}.
 *
 * <p>Use this base class when a test needs real HTTP networking, server port
 * binding, or {@code TestRestTemplate}. For normal controller tests, prefer
 * {@link AbstractSagaWebIT}.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
public abstract class AbstractSagaRandomPortIT extends AbstractSagaPostgresTestcontainersBase {
}