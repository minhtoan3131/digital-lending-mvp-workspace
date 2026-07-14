package com.digitalbank.lending.bff.dashboard.application;

/** Reads the account balance required by the Dashboard. */
public interface AccountBalanceReader {

    AvailableBalance read(String accountRef, String correlationId);
}
