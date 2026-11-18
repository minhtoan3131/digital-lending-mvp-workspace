package com.digitalbank.lending.bff.dashboard.application;

public record CustomerProfile(String legalName) {

    public CustomerProfile {
        if (legalName == null || legalName.isBlank()) {
            throw new IllegalArgumentException("legalName must not be blank");
        }
    }
}
