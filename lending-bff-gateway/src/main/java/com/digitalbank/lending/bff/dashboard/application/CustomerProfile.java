package com.digitalbank.lending.bff.dashboard.application;

/**
 * Customer profile data accepted by the Dashboard application.
 *
 * @param legalName the non-blank customer name used in the greeting
 */
public record CustomerProfile(String legalName) {

    public CustomerProfile {
        if (legalName == null || legalName.isBlank()) {
            throw new IllegalArgumentException("legalName must not be blank");
        }
    }
}
