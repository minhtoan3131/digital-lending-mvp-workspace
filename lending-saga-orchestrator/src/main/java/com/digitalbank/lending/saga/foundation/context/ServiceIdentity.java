package com.digitalbank.lending.saga.foundation.context;

import java.util.Set;

/**
 * Represents an internal service that calls Saga.
 *
 * <p>For this MVP, the main service caller is the BFF.
 * Saga uses this identity after the service token is valid.
 */
public record ServiceIdentity(
        String authorizedParty,
        Set<String> scopes
) {

    public ServiceIdentity {
        if (authorizedParty == null || authorizedParty.isBlank()) {
            throw new IllegalArgumentException("authorizedParty must not be blank");
        }
        scopes = scopes == null ? Set.of() : Set.copyOf(scopes);
    }

    /**
     * Checks if the service token has one scope.
     *
     * @param scope the scope to check
     * @return true when the scope exists
     */
    public boolean hasScope(String scope) {
        return scopes.contains(scope);
    }
}