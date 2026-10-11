package com.digitalbank.lending.saga.loanapplication.adapter.out.otp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * Protects startup rules without printing the configured OTP in test output.
 */
class ContractOtpVerificationPropertiesTest {

    @Test
    void validate_ShouldAcceptConfiguration_WhenDisabledFixtureIsEmpty() {
        ContractOtpVerificationProperties properties = new ContractOtpVerificationProperties(
                ContractOtpVerificationProperties.Mode.DISABLED,
                "");

        assertThatCode(properties::validate).doesNotThrowAnyException();
    }

    @Test
    void validate_ShouldAcceptConfiguration_WhenFixtureContainsSixDigits() {
        ContractOtpVerificationProperties properties = configuredProperties();

        assertThatCode(properties::validate).doesNotThrowAnyException();
    }

    @Test
    void validate_ShouldRejectConfiguration_WhenDisabledModeHasFixture() {
        ContractOtpVerificationProperties properties = new ContractOtpVerificationProperties(
                ContractOtpVerificationProperties.Mode.DISABLED,
                "123456");

        assertThatThrownBy(properties::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(
                        "contract-signing.otp.fixture-code must be empty when mode is DISABLED");
    }

    @Test
    void validate_ShouldRejectConfiguration_WhenConfiguredFixtureHasInvalidShape() {
        ContractOtpVerificationProperties properties = new ContractOtpVerificationProperties(
                ContractOtpVerificationProperties.Mode.CONFIGURED_FIXTURE,
                "12345");

        assertThatThrownBy(properties::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("contract-signing.otp.fixture-code must contain exactly six digits");
    }

    @Test
    void toString_ShouldRedactFixture() {
        assertThat(configuredProperties().toString())
                .contains("fixtureCode=REDACTED")
                .doesNotContain("123456");
    }

    private static ContractOtpVerificationProperties configuredProperties() {
        return new ContractOtpVerificationProperties(
                ContractOtpVerificationProperties.Mode.CONFIGURED_FIXTURE,
                "123456");
    }
}
