package com.digitalbank.lending.saga.foundation.context;

import java.util.Set;

/**
 * An operations user that calls the Saga. In this MVP it can use protected operations endpoints.
 */
public record OperatorIdentity(
        String subject,
        Set<String> roles,
        Set<String> scopes
) {

    public OperatorIdentity {
        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("subject must not be blank");
        }
        roles = roles == null ? Set.of() : Set.copyOf(roles);
        scopes = scopes == null ? Set.of() : Set.copyOf(scopes);
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }

    public boolean hasScope(String scope) {
        return scopes.contains(scope);
    }
}