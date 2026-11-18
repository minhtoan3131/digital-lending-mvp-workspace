package com.digitalbank.lending.bff.foundation.context;

import java.util.Set;

/**
 * The identity of a customer after the JWT is checked. It is not the raw JWT.
 *
 * <p>{@code subject} is the {@code sub} claim. {@code cifCode} is the {@code cifCode} claim.
 * {@code primaryAccountRef} comes from the checked JWT and tells the Dashboard which account to
 * read.
 * The subject and CIF code must not be blank. The scope set is copied, so other code cannot change
 * it.</p>
 */

public record CustomerIdentity(
        String subject,
        String cifCode,
        String primaryAccountRef,
        Set<String> scopes
) {
    public CustomerIdentity {
        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("subject must not be blank");
        }
        if (cifCode == null || cifCode.isBlank()) {
            throw new IllegalArgumentException("cifCode must not be blank");
        }
        if (primaryAccountRef == null || primaryAccountRef.isBlank()) {
            throw new IllegalArgumentException("primaryAccountRef must not be blank");
        }
        scopes = scopes == null ? Set.of() : Set.copyOf(scopes);
    }

    public boolean hasScope(String scope) {
        return scopes.contains(scope);
    }
}
