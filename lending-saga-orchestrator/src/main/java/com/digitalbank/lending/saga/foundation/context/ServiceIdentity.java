package com.digitalbank.lending.saga.foundation.context;

import java.util.Set;

/**
 * An internal service that calls the Saga, mainly the BFF. Used after the service token is valid.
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

    public boolean hasScope(String scope) {
        return scopes.contains(scope);
    }
}