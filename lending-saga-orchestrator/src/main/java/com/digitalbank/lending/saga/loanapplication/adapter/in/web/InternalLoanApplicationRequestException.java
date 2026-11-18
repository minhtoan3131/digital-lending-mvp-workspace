package com.digitalbank.lending.saga.loanapplication.adapter.in.web;

final class InternalLoanApplicationRequestException extends RuntimeException {

    InternalLoanApplicationRequestException() {
        super("The internal loan application request is invalid.");
    }
}
