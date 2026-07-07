package com.digitalbank.lending.simulator;

import com.digitalbank.lending.simulator.platform.security.TestSimulatorJwtDecoderConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Base class for Simulator Spring Boot integration tests.
 *
 * <p>This class starts the full Simulator Spring application context with
 * the {@code test} profile.
 *
 * <p>It also inherits PostgreSQL Testcontainers setup and database cleanup
 * from {@link AbstractSimulatorPostgresTestcontainersBase}.
 *
 * <p>Use this base class for integration tests that need Spring beans,
 * Flyway migrations, JPA repositories, transactions, and PostgreSQL.
 *
 * <p>This class is for Simulator tests only. It must not be used by BFF or
 * Saga tests.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestSimulatorJwtDecoderConfiguration.class)
public abstract class AbstractSimulatorSpringBootIT extends AbstractSimulatorPostgresTestcontainersBase{

}