package com.digitalbank.lending.bff.foundation.context;

import java.util.Set;

/**
 * Holds the identity of a customer after the JWT is checked.
 *
 * <p>This object is used inside the BFF application. It is not the raw JWT.
 * It only keeps the customer data that the BFF needs.
 *
 * <p>The {@code subject} comes from the JWT {@code sub} claim.
 * The {@code cifCode} comes from the JWT {@code cifCode} claim.
 * The {@code scopes} show what the customer can do.
 *
 * <p>The subject and CIF code must not be blank. The scope set is always
 * copied, so other code cannot change it from outside.
 */

public record CustomerIdentity(
        String subject,
        String cifCode,
        Set<String> scopes
) {
    public CustomerIdentity {
        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("subject must not be blank");
        }
        if (cifCode == null || cifCode.isBlank()) {
            throw new IllegalArgumentException("cifCode must not be blank");
        }
        scopes = scopes == null ? Set.of() : Set.copyOf(scopes);
    }

    public boolean hasScope(String scope) {
        return scopes.contains(scope);
    }
}
