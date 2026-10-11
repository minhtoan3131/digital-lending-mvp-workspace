package com.digitalbank.lending.saga.loanapplication.adapter.out.otp;

import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Holds the MVP contract OTP verification mode and fixture.
 *
 * <p>The fixture is allowed only in {@link Mode#CONFIGURED_FIXTURE}. The
 * generated record {@code toString()} is overridden so configuration dumps
 * cannot reveal the fixture.</p>
 */
@ConfigurationProperties(prefix = "digital-lending.saga.contract-signing.otp")
public record ContractOtpVerificationProperties(Mode mode, String fixtureCode) {

    private static final Pattern OTP_PATTERN = Pattern.compile("^[0-9]{6}$");

    public ContractOtpVerificationProperties {
        fixtureCode = fixtureCode == null ? "" : fixtureCode;
    }

    /**
     * Validates the complete mode/fixture pair during application startup.
     */
    public void validate() {
        if (mode == null) {
            throw new IllegalStateException("contract-signing.otp.mode must be configured");
        }
        if (mode == Mode.DISABLED && !fixtureCode.isEmpty()) {
            throw new IllegalStateException(
                    "contract-signing.otp.fixture-code must be empty when mode is DISABLED");
        }
        if (mode == Mode.CONFIGURED_FIXTURE && !OTP_PATTERN.matcher(fixtureCode).matches()) {
            throw new IllegalStateException(
                    "contract-signing.otp.fixture-code must contain exactly six digits");
        }
    }

    @Override
    public String toString() {
        return "ContractOtpVerificationProperties[mode=" + mode
                + ", fixtureCode=REDACTED]";
    }

    /**
     * Selects whether the MVP verifier is available in the current environment.
     */
    public enum Mode {
        DISABLED,
        CONFIGURED_FIXTURE
    }
}
