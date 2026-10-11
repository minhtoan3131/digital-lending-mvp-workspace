package com.digitalbank.lending.bff.loanapplication.application;

import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Delegates one signing command to the signing capability.
 *
 * <p>Saga owns state, OTP verification, and same-version replay. This service
 * neither performs a preliminary GET nor retries an uncertain POST result.</p>
 */
@Service
public final class SignLoanContractService implements SignLoanContractUseCase {

    private final SignLoanContractPort signingPort;

    public SignLoanContractService(SignLoanContractPort signingPort) {
        this.signingPort = signingPort;
    }

    @Override
    public SignLoanContractResult sign(SignLoanContractCommand command) {
        return signingPort.sign(Objects.requireNonNull(command, "command must not be null"));
    }
}
