package com.digitalbank.lending.saga.platform.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.digitalbank.lending.saga.platform.correlation.CorrelationContext;
import com.digitalbank.lending.saga.platform.correlation.CorrelationIdFilter;
import com.digitalbank.lending.saga.platform.correlation.CorrelationIdResolver;
import com.digitalbank.lending.saga.platform.logging.SensitiveValueMasker;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tests the Saga global exception handler.
 *
 * <p>These tests use standalone MockMvc to check exception mapping without
 * starting the full Spring Boot application context.
 *
 * <p>The tests prove that technical exceptions are converted to the standard
 * Saga error response format.
 *
 * <p>The response must include the correlation ID and must not expose raw
 * exception messages, tokens, secrets, database URLs, or internal details.
 */
class SagaGlobalExceptionHandlerTest {

    private static final String CORRELATION_ID = "11111111-1111-4111-8111-111111111111";

    private MockMvc mockMvc;

    /**
     * Creates a standalone MVC test setup with the global exception handler
     * and the correlation ID filter.
     *
     * <p>The fixed clock makes the error response timestamp stable for tests.
     */
    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-07-01T00:00:00Z"), ZoneOffset.UTC);

        mockMvc = MockMvcBuilders
                .standaloneSetup(new ErrorProbeController())
                .setControllerAdvice(new SagaGlobalExceptionHandler(
                        new SagaApiErrorResponseFactory(clock),
                        new SensitiveValueMasker()
                ))
                .addFilters(new CorrelationIdFilter(new CorrelationIdResolver()))
                .build();
    }

    /**
     * Checks that invalid request errors are mapped to HTTP 400.
     *
     * <p>The response must contain a safe error code and the request
     * correlation ID. It must not expose the raw exception message.
     */
    @Test
    void globalExceptionHandler_ShouldReturnSafeBadRequestBody_WhenIllegalArgumentExceptionIsThrown() throws Exception {
        var mvcResult = mockMvc.perform(get("/probe/invalid")
                        .header(CorrelationContext.HEADER_NAME, CORRELATION_ID))
                .andReturn();

        String body = mvcResult.getResponse().getContentAsString();

        assertThat(mvcResult.getResponse().getStatus()).isEqualTo(400);
        assertThat(body).contains("\"code\":\"INVALID_REQUEST\"");
        assertThat(body).contains("\"correlationId\":\"" + CORRELATION_ID + "\"");
        assertThat(body).doesNotContain("secret-token");
    }

    /**
     * Checks that persistence errors are mapped to HTTP 500.
     *
     * <p>The response must use a safe persistence error code. It must not
     * expose database URLs or passwords.
     */
    @Test
    void globalExceptionHandler_ShouldReturnSafePersistenceErrorBody_WhenDataAccessExceptionIsThrown() throws Exception {
        var mvcResult = mockMvc.perform(get("/probe/persistence")
                        .header(CorrelationContext.HEADER_NAME, CORRELATION_ID))
                .andReturn();

        String body = mvcResult.getResponse().getContentAsString();

        assertThat(mvcResult.getResponse().getStatus()).isEqualTo(500);
        assertThat(body).contains("\"code\":\"PERSISTENCE_ERROR\"");
        assertThat(body).contains("\"correlationId\":\"" + CORRELATION_ID + "\"");
        assertThat(body).doesNotContain("jdbc:postgresql", "password");
    }

    /**
     * Checks that unknown errors are mapped to a safe HTTP 500 response.
     *
     * <p>The response must not expose Bearer tokens or raw token text.
     */
    @Test
    void globalExceptionHandler_ShouldReturnSafeInternalErrorBody_WhenUnknownExceptionIsThrown() throws Exception {
        var mvcResult = mockMvc.perform(get("/probe/internal")
                        .header(CorrelationContext.HEADER_NAME, CORRELATION_ID))
                .andReturn();

        String body = mvcResult.getResponse().getContentAsString();

        assertThat(mvcResult.getResponse().getStatus()).isEqualTo(500);
        assertThat(body).contains("\"code\":\"INTERNAL_ERROR\"");
        assertThat(body).contains("\"correlationId\":\"" + CORRELATION_ID + "\"");
        assertThat(body).doesNotContain("Bearer", "raw-token");
    }

    /**
     * Test controller used to trigger exception mapping paths.
     *
     * <p>This controller is used only by this test class. It is not a Saga
     * business API.
     */
    @RestController
    static class ErrorProbeController {

        /**
         * Throws an invalid request exception with sensitive text.
         */
        @GetMapping("/probe/invalid")
        void invalid() {
            throw new IllegalArgumentException("Invalid value secret-token");
        }

        /**
         * Throws a persistence exception with database and secret text.
         */
        @GetMapping("/probe/persistence")
        void persistence() {
            throw new DataAccessResourceFailureException(
                    "Cannot connect jdbc:postgresql://localhost/db password=local-secret"
            );
        }

        /**
         * Throws an unknown exception with token-like text.
         */
        @GetMapping("/probe/internal")
        void internal() {
            throw new IllegalStateException("Unexpected Bearer raw-token");
        }
    }
}