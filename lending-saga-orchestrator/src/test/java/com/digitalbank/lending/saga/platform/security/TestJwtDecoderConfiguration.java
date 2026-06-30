package com.digitalbank.lending.saga.platform.security;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * Provides a test JWT decoder.
 *
 * <p>MockMvc jwt() adds the authentication directly.
 * This decoder should not be called in these tests.
 */
@TestConfiguration
public class TestJwtDecoderConfiguration {

    @Bean
    @Primary
    JwtDecoder testJwtDecoder() {
        return token -> {
            throw new UnsupportedOperationException("MockMvc jwt() should provide the authentication directly");
        };
    }
}
