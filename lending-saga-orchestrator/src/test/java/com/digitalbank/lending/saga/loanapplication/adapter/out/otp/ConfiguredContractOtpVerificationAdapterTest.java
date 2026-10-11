package com.digitalbank.lending.saga.loanapplication.adapter.out.otp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.digitalbank.lending.saga.loanapplication.api.ContractOtpVerificationUnavailableException;
import org.junit.jupiter.api.Test;

/**
 * Protects accepted, rejected, and unavailable OTP outcomes without Spring.
 */
class ConfiguredContractOtpVerificationAdapterTest {

    @Test
    void verify_ShouldAcceptOtp_WhenItMatchesConfiguredFixture() {
        ConfiguredContractOtpVerificationAdapter adapter = configuredAdapter();

        assertThat(adapter.verify("123456")).isTrue();
    }

    @Test
    void verify_ShouldRejectOtp_WhenItDoesNotMatchConfiguredFixture() {
        ConfiguredContractOtpVerificationAdapter adapter = configuredAdapter();

        assertThat(adapter.verify("654321")).isFalse();
    }

    @Test
    void verify_ShouldReportUnavailable_WhenModeIsDisabled() {
        ContractOtpVerificationProperties properties = new ContractOtpVerificationProperties(
                ContractOtpVerificationProperties.Mode.DISABLED,
                "");
        ConfiguredContractOtpVerificationAdapter adapter =
                new ConfiguredContractOtpVerificationAdapter(properties);

        assertThatThrownBy(() -> adapter.verify("123456"))
                .isInstanceOf(ContractOtpVerificationUnavailableException.class)
                .hasMessage("The service is temporarily unavailable.")
                .hasMessageNotContaining("123456");
    }

    private static ConfiguredContractOtpVerificationAdapter configuredAdapter() {
        ContractOtpVerificationProperties properties = new ContractOtpVerificationProperties(
                ContractOtpVerificationProperties.Mode.CONFIGURED_FIXTURE,
                "123456");
        return new ConfiguredContractOtpVerificationAdapter(properties);
    }
}
