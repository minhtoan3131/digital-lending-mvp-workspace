package com.digitalbank.lending.bff.loanapplication.application;

public interface ConfirmDisbursementUseCase {

    ConfirmDisbursementResult confirm(ConfirmDisbursementCommand command);
}
