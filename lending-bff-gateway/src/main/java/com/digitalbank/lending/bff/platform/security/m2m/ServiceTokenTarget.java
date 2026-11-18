package com.digitalbank.lending.bff.platform.security.m2m;

/**
 * The downstream services that can receive a BFF service token. Not used for Customer JWTs.
 */

public enum ServiceTokenTarget {
    SAGA,
    SIMULATOR
}