package com.digitalbank.lending.bff.loanapplication.adapter.in.web;

/** Signals invalid public request data without retaining the submitted value. */
final class LoanApplicationRequestException extends RuntimeException {

    LoanApplicationRequestException() {
        super("The request is invalid.");
    }
}
