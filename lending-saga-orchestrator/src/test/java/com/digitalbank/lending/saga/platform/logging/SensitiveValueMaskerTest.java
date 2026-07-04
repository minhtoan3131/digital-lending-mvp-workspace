package com.digitalbank.lending.saga.platform.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Tests sensitive value masking rules.
 *
 * <p>These tests prove that common sensitive values are replaced before text
 * can be written to logs or safe error data.
 *
 * <p>The masker must hide Bearer tokens, form-encoded secrets, and simple
 * JSON secret fields.
 */
class SensitiveValueMaskerTest {

    private final SensitiveValueMasker masker = new SensitiveValueMasker();

    /**
     * Checks that Bearer token values are masked.
     */
    @Test
    void masker_ShouldMaskBearerToken_WhenTextContainsAuthorizationHeader() {
        String result = masker.mask("Authorization: Bearer eyJhbGciOiJSUzI1NiJ9.token");

        assertThat(result).contains("Bearer <masked>");
        assertThat(result).doesNotContain("eyJhbGciOiJSUzI1NiJ9.token");
    }

    /**
     * Checks that sensitive form-encoded values are masked.
     */
    @Test
    void masker_ShouldMaskFormSecrets_WhenTextContainsClientSecretAndPassword() {
        String result = masker.mask("client_secret=abc123&password=secret");

        assertThat(result).contains("client_secret=<masked>");
        assertThat(result).contains("password=<masked>");
        assertThat(result).doesNotContain("abc123");
        assertThat(result).doesNotContain("password=secret");
        assertThat(result).doesNotContain("client_secret=abc123");
    }

    /**
     * Checks that sensitive JSON string fields are masked.
     */
    @Test
    void masker_ShouldMaskJsonSecrets_WhenTextContainsTokenAndClientSecretFields() {
        String result = masker.mask("{\"access_token\":\"abc\",\"clientSecret\":\"def\"}");

        assertThat(result).contains("\"access_token\":\"<masked>\"");
        assertThat(result).contains("\"clientSecret\":\"<masked>\"");
        assertThat(result).doesNotContain("abc", "def");
    }
}