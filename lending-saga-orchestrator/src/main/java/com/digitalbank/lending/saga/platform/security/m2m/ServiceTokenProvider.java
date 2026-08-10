package com.digitalbank.lending.saga.platform.security.m2m;

/**
 * Provides a service token with the exact scope for one provider operation.
 */
public interface ServiceTokenProvider {

    ServiceToken getToken(ServiceTokenOperation operation);
}

