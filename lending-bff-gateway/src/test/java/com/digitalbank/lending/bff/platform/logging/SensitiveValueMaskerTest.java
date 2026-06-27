package com.digitalbank.lending.bff.platform.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Tests masking of sensitive values before logging.
 *
 * <p>These tests check that tokens, client secrets, passwords,
 * and sensitive HTTP headers are hidden.
 *
 * <p>The tests only check simple masking rules for the BFF MVP.
 * They do not test full request or response logging.
 */
class SensitiveValueMaskerTest {

    @Test
    void mask_ShouldMaskBearerToken_WhenTextHasAuthorizationBearer() {
        String value = "Authorization: Bearer eyJhbGciOiJSUzI1NiJ9.payload.signature";

        assertThat(SensitiveValueMasker.mask(value))
                .isEqualTo("Authorization: Bearer <masked>");
    }

    @Test
    void mask_ShouldMaskClientSecret_WhenTextHasClientSecret() {
        String value = "grant_type=client_credentials&client_secret=local_bff_service_client_secret";

        assertThat(SensitiveValueMasker.mask(value))
                .isEqualTo("grant_type=client_credentials&client_secret=<masked>");
    }


    @Test
    void mask_ShouldMaskPassword_WhenTextHasPassword() {
        String value = "username=customer-user-001&password=local_customer_password";

        assertThat(SensitiveValueMasker.mask(value))
                .isEqualTo("username=customer-user-001&password=<masked>");
    }


    @Test
    void maskHeader_ShouldMaskHeaderValue_WhenHeaderIsSensitive() {
        assertThat(SensitiveValueMasker.maskHeader("Authorization", "Bearer token"))
                .isEqualTo("<masked>");

        assertThat(SensitiveValueMasker.maskHeader("Cookie", "SESSION=abc"))
                .isEqualTo("<masked>");
    }
}