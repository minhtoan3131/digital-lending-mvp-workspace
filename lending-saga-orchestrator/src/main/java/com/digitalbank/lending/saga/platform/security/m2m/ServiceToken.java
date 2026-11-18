package com.digitalbank.lending.saga.platform.security.m2m;

import java.time.Instant;

/**
 * A service access token for calls between services.
 *
 * <p>{@link #toString()} masks the raw token so it does not leak into logs.</p>
 */
public record ServiceToken(String accessToken, String tokenType, Instant expiresAt) {

    public ServiceToken {
        if (accessToken == null || accessToken.isBlank()) {
            throw new IllegalArgumentException("accessToken must not be blank");
        }
        if (!"Bearer".equals(tokenType)) {
            throw new IllegalArgumentException("tokenType must be Bearer");
        }
        if (expiresAt == null) {
            throw new IllegalArgumentException("expiresAt must not be null");
        }
    }

    public String authorizationHeaderValue() {
        return tokenType + " " + accessToken;
    }

    /**
     * Returns {@code false} when the token is inside the refresh skew before expiry.
     */
    public boolean isUsableAt(Instant now, long refreshSkewSeconds) {
        return now.plusSeconds(refreshSkewSeconds).isBefore(expiresAt);
    }

    @Override
    public String toString() {
        return "ServiceToken[tokenType=" + tokenType
                + ", accessToken=<masked>, expiresAt=" + expiresAt + "]";
    }
}