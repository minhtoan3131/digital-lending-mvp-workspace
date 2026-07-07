package com.digitalbank.lending.simulator;

import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

import com.digitalbank.lending.simulator.platform.security.TestSimulatorJwtDecoderConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Base class for Simulator web integration tests.
 *
 * <p>This class starts the full Simulator Spring application context with an
 * embedded web server on a random port.
 *
 * <p>The {@code test} profile is used so tests can run with test
 * configuration instead of local runtime configuration.
 *
 * <p>It also inherits PostgreSQL Testcontainers setup and database cleanup
 * from {@link AbstractSimulatorPostgresTestcontainersBase}.
 *
 * <p>Use this base class for tests that need real HTTP behavior, Spring MVC
 * filters, web error handling, actuator endpoints, or future Simulator REST
 * endpoints.
 *
 * <p>This class is for Simulator tests only. It must not be used by BFF or
 * Saga tests.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@Import(TestSimulatorJwtDecoderConfiguration.class)
public abstract class AbstractSimulatorRandomPortIT
        extends AbstractSimulatorPostgresTestcontainersBase {
}