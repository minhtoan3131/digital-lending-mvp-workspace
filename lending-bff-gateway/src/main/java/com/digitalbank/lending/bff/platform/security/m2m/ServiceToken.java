package com.digitalbank.lending.bff.platform.security.m2m;

import java.time.Instant;

/**
 * Holds a service access token for a downstream call.
 *
 * <p>This token is used by the BFF when it calls another service, such as
 * Saga or Simulator. It is not a Customer JWT.
 *
 * <p>The token type must be {@code Bearer}. The access token and expiration
 * time are required.
 *
 * <p>This record can create the {@code Authorization} header value and can
 * check if the token is still usable before it expires.
 *
 * <p>The {@code toString()} method masks the access token.
 *
 * @param accessToken the raw service access token
 * @param tokenType the token type, must be {@code Bearer}
 * @param expiresAt the time when the token expires
 */
public record ServiceToken(String accessToken, String tokenType, Instant expiresAt) {

    /**
     * Creates a service token and checks required values.
     *
     * <p>The access token must not be blank. The token type must be
     * {@code Bearer}. The expiration time must not be null.
     */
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

    /**
     * Creates the value for the HTTP {@code Authorization} header.
     *
     * @return the Bearer authorization header value
     */
    public String authorizationHeaderValue() {
        return tokenType + " " + accessToken;
    }

    /**
     * Checks if this token can still be used at the given time.
     *
     * <p>The skew gives a safety window before expiration. If the token will
     * expire inside that window, this method returns {@code false}.
     *
     * @param now the time to check from
     * @param refreshSkewSeconds the safety window in seconds
     * @return {@code true} if the token is still usable
     */
    public boolean isUsableAt(Instant now, long refreshSkewSeconds) {
        return now.plusSeconds(refreshSkewSeconds).isBefore(expiresAt);
    }

    /**
     * Returns a safe text form of this token.
     *
     * <p>The access token is always masked.
     *
     * @return a safe text form for logs
     */
    @Override
    public String toString() {
        return "ServiceToken[tokenType=" + tokenType + ", accessToken=<masked>, expiresAt=" + expiresAt + "]";
    }
}