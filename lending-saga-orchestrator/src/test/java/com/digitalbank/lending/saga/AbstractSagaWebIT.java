package com.digitalbank.lending.saga;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Base class for Saga web integration tests with MockMvc.
 *
 * <p>This class starts the full Saga Spring application context and
 * configures {@link MockMvc}.
 *
 * <p>Use this base class when a test needs to call Saga HTTP endpoints
 * through the Spring MVC test layer without starting a real web server.
 *
 * <p>The test still uses the {@code test} profile and the shared PostgreSQL
 * Testcontainers setup from the parent classes.
 */
@AutoConfigureMockMvc
public abstract class AbstractSagaWebIT extends AbstractSagaSpringBootIT {

    /**
     * MockMvc client used to call Saga HTTP endpoints in tests.
     */
    @Autowired
    protected MockMvc mockMvc;
}