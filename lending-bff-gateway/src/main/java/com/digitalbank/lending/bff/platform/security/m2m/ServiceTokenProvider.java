package com.digitalbank.lending.bff.platform.security.m2m;

/**
 * Provides service access tokens for BFF outbound calls.
 *
 * <p>The BFF uses these tokens when it calls another internal service,
 * such as Saga or Simulator.
 *
 * <p>This provider must not return a customer token.
 * It must return a service token for the requested target.
 */
public interface ServiceTokenProvider {

    /**
     * Gets a valid service token for the target service.
     *
     * <p>The implementation may reuse a cached token if it is still valid.
     * If the token is missing or near expiry, it may request a new token.
     *
     * @param target the internal service that the BFF wants to call
     * @return a valid service token for the target service
     * @throws ServiceTokenUnavailableException when the token cannot be created
     */
    ServiceToken getToken(ServiceTokenTarget target);
}