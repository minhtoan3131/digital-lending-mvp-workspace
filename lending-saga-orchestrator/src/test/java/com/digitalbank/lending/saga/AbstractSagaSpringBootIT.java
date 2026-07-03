package com.digitalbank.lending.saga;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Base class for Saga Spring Boot integration tests.
 *
 * <p>This class starts the full Saga Spring application context with the
 * {@code test} profile.
 *
 * <p>It also inherits the PostgreSQL Testcontainers setup from
 * {@link AbstractSagaPostgresTestcontainersBase}.
 *
 * <p>Use this base class for integration tests that need Spring beans,
 * transactions, Flyway, JPA, or application configuration, but do not need
 * HTTP request execution.
 */
@SpringBootTest
@ActiveProfiles("test")
public abstract class AbstractSagaSpringBootIT extends AbstractSagaPostgresTestcontainersBase {

}