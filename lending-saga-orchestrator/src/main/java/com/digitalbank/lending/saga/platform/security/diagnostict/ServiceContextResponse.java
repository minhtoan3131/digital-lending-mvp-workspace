package com.digitalbank.lending.saga.platform.security.diagnostict;

import java.util.List;

/**
 * Response for the service context endpoint.
 *
 * @param authorizedParty the service client id from the token
 * @param scopes the service token scopes
 */
public record ServiceContextResponse(
        String authorizedParty,
        List<String> scopes
) {
}