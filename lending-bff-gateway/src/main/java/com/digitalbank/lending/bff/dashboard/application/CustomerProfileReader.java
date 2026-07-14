package com.digitalbank.lending.bff.dashboard.application;

/** Reads the customer profile required by the Dashboard. */
public interface CustomerProfileReader {

    CustomerProfile read(String customerNo, String correlationId);
}
