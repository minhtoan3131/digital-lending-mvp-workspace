package com.digitalbank.lending.bff.loanapplication.application;

import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Passes one confirmation to Saga. Saga decides every rule. This service does not read the
 * application first and does not retry.
 */
@Service
public final class ConfirmDisbursementService implements ConfirmDisbursementUseCase {

    private final ConfirmDisbursementPort confirmationPort;

    public ConfirmDisbursementService(ConfirmDisbursementPort confirmationPort) {
        this.confirmationPort = confirmationPort;
    }

    @Override
    public ConfirmDisbursementResult confirm(ConfirmDisbursementCommand command) {
        return confirmationPort.confirm(Objects.requireNonNull(command, "command must not be null"));
    }
}
