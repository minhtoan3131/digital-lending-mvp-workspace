package com.digitalbank.lending.bff.platform.security.m2m;

/**
 * Lists downstream services that can receive a BFF service token.
 *
 * <p>The BFF uses this enum to choose the token target.
 * Each target can have its own audience, scope, or token setting.
 *
 * <p>This enum is for service-to-service calls from BFF.
 * It is not used for Customer JWT tokens.
 */

public enum ServiceTokenTarget {
    SAGA,
    SIMULATOR
}