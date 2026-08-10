package com.digitalbank.lending.saga.platform.security.m2m;

import java.time.Instant;

/**
 * Represents a machine-to-machine (M2M) service access token used for secure inter-service communication.
 *
 * <p><b>Security Protection:</b> The raw token string is automatically masked in {@link #toString()}
 * to prevent sensitive credentials from leaking into application logs.</p>
 *
 * @param accessToken The raw OAuth2/JWT access token string (must not be blank).
 * @param tokenType The authorization scheme type (must be {@code "Bearer"}).
 * @param expiresAt The UTC timestamp when this token expires (must not be null).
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

    /**
     * Formats the token into a standard HTTP Authorization header value (e.g., "Bearer <token>").
     *
     * @return The formatted authorization header value.
     */
    public String authorizationHeaderValue() {
        return tokenType + " " + accessToken;
    }

    /**
     * Checks if the token is still valid for use, taking into account a safety refresh buffer.
     *
     * @param now The current timestamp to evaluate against.
     * @param refreshSkewSeconds The safety buffer in seconds before expiration to prevent using an expiring token.
     * @return {@code true} if the token is safe to use; {@code false} otherwise.
     */
    public boolean isUsableAt(Instant now, long refreshSkewSeconds) {
        return now.plusSeconds(refreshSkewSeconds).isBefore(expiresAt);
    }

    /**
     * Returns a string representation of this token with the {@code accessToken} masked for safe logging.
     *
     * @return A log-safe string representation of the service token.
     */
    @Override
    public String toString() {
        return "ServiceToken[tokenType=" + tokenType
                + ", accessToken=<masked>, expiresAt=" + expiresAt + "]";
    }
}