package com.digitalbank.lending.saga.loanapplication.adapter.out.otp;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Fails application startup when the contract OTP configuration is unsafe.
 */
@Component
final class ContractOtpVerificationConfigurationValidator implements ApplicationRunner {

    private final ContractOtpVerificationProperties properties;

    ContractOtpVerificationConfigurationValidator(
            ContractOtpVerificationProperties properties) {
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        properties.validate();
    }
}
