package com.digitalbank.lending.saga.platform.security.m2m;

/**
 * Identifies the exact Simulator operation that needs a service token.
 */
public enum ServiceTokenOperation {
    AML,
    CIC,
    EKYC,
    RULE
}