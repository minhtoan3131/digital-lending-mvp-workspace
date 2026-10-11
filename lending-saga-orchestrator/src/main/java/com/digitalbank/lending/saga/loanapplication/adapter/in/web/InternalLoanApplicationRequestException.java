package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

/**
 * Reports invalid transport input without carrying rejected values.
 */
final class InternalLoanApplicationRequestException extends RuntimeException {

    InternalLoanApplicationRequestException() {
        super("The internal loan application request is invalid.");
    }
}
