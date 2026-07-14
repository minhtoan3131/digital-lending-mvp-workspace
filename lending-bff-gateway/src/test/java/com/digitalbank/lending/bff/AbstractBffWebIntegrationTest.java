package com.digitalbank.lending.bff;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Base class for BFF web integration tests.
 *
 * <p>This class starts the Spring Boot test context with the {@code test}
 * profile and configures {@link MockMvc}.
 *
 * <p>Test classes can extend this class when they need to call BFF HTTP
 * endpoints through MockMvc.
 *
 * <p>This class also provides a test JWT decoder. In these tests,
 * authentication is normally provided by MockMvc {@code jwt()} support,
 * so the test decoder should not be called.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(AbstractBffWebIntegrationTest.TestJwtDecoderConfiguration.class)
public abstract class AbstractBffWebIntegrationTest {

    /**
     * MockMvc used to call BFF HTTP endpoints in tests.
     */
    @Autowired
    protected MockMvc mockMvc;

    /**
     * Provides test beans for BFF web integration tests.
     *
     * <p>This configuration replaces the real JWT decoder with a test decoder.
     * This keeps tests from calling the real identity provider.
     */
    @TestConfiguration
    public static class TestJwtDecoderConfiguration {

        /**
         * Creates a test JWT decoder.
         *
         * <p>Most tests use MockMvc {@code jwt()} support to provide
         * authentication directly. If this decoder is called, the test setup
         * is probably wrong.
         *
         * @return the test JWT decoder
         */
        @Bean
        @Primary
        public JwtDecoder testJwtDecoder() {
            return token -> {
                throw new UnsupportedOperationException("MockMvc jwt() should provide the authentication directly");
            };
        }
    }
}
