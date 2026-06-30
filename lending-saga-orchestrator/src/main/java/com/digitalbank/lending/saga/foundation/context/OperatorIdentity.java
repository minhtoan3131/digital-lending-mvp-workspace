package com.digitalbank.lending.saga.foundation.context;

import java.util.Set;

/**
 * Represents an operations user that calls Saga.
 *
 * <p>For this MVP, an operator can use protected operations endpoints.
 * Real manual resolution is not added in this work.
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

    /**
     * Checks if the operator has one role.
     *
     * @param role the role to check
     * @return true when the role exists
     */
    public boolean hasRole(String role) {
        return roles.contains(role);
    }

    /**
     * Checks if the operator has one scope.
     *
     * @param scope the scope to check
     * @return true when the scope exists
     */
    public boolean hasScope(String scope) {
        return scopes.contains(scope);
    }
}