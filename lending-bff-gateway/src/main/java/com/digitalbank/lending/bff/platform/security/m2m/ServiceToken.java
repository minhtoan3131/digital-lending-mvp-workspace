package com.digitalbank.lending.bff.platform.security.m2m;

import java.time.Instant;

/**
 * A service access token for a call from the BFF to another service, such as Saga or Simulator.
 * It is not a Customer JWT. The token type must be {@code Bearer}. {@code toString()} masks the
 * token.
 */
public record ServiceToken(String accessToken, String tokenType, Instant expiresAt) {

    public ServiceToken {
        if (accessToken == null || accessToken.isBlank()) {
            throw new IllegalArgumentException("accessToken must not be blank");
        }
        if (tokenType == null || tokenType.isBlank()) {
            throw new IllegalArgumentException("tokenType must not be blank");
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
     * Returns {@code false} when the token expires inside the safety window (the skew).
     */
    public boolean isUsableAt(Instant now, long refreshSkewSeconds) {
        return now.plusSeconds(refreshSkewSeconds).isBefore(expiresAt);
    }

    @Override
    public String toString() {
        return "ServiceToken[tokenType=" + tokenType + ", accessToken=<masked>, expiresAt=" + expiresAt + "]";
    }
}