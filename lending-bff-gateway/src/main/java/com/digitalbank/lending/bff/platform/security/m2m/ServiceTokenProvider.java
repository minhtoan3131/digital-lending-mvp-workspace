package com.digitalbank.lending.bff.platform.security.m2m;

/**
 * Provides service tokens for calls from the BFF to Saga or Simulator.
 * It must never return a Customer JWT.
 */
public interface ServiceTokenProvider {

    /**
     * Returns a valid service token for the target. An implementation may reuse a cached token.
     *
     * @throws ServiceTokenUnavailableException when the token cannot be created
     */
    ServiceToken getToken(ServiceTokenTarget target);
}