package com.digitalbank.lending.saga.platform.security;

import com.digitalbank.lending.saga.platform.runtime.SagaRuntimeProperties;
import com.digitalbank.lending.saga.platform.security.jwt.JwtClaimSetReader;
import java.util.function.Supplier;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

/**
 * Creates authorization rules for Saga token types.
 *
 * <p>This class is used by Saga security configuration.
 * It creates rules for internal APIs and operations APIs.
 *
 * <p>Internal APIs must be called by the trusted BFF service token.
 * Operations APIs must be called by an operator token.
 *
 * <p>This class does not check JWT signature, issuer, or expiration.
 * Those checks are done by the OAuth2 Resource Server before these
 * authorization rules are used.
 */
final class SagaTokenAuthorizationManagers {

    /**
     * Scope required when BFF calls Saga internal APIs.
     */
    static final String SAGA_INVOKE_SCOPE = "lending.saga.invoke";

    /**
     * Scope required when an operator reads operations data.
     */
    static final String MANUAL_READ_SCOPE = "lending.manual.read";

    /**
     * Role required for operations users.
     */
    static final String OPERATIONS_ROLE = "LENDING_OPERATIONS";

    private SagaTokenAuthorizationManagers() {
    }

    /**
     * Creates an authorization rule for internal Saga endpoints.
     *
     * <p>The token must be for the Saga service audience.
     * It must come from the trusted BFF client and must have the
     * Saga invoke scope.
     *
     * @param properties Saga runtime properties
     * @return an authorization manager for BFF service tokens
     */
    static AuthorizationManager<RequestAuthorizationContext> bffServiceToken(
            SagaRuntimeProperties properties
    ) {
        return (authentication, context) ->
                new AuthorizationDecision(isBffServiceToken(authentication, properties));
    }

    /**
     * Creates an authorization rule for operations endpoints.
     *
     * <p>The token must be for the operator audience.
     * It must have an operator subject, the operations role, and
     * the manual read scope.
     *
     * @param properties Saga runtime properties
     * @return an authorization manager for operator tokens
     */
    static AuthorizationManager<RequestAuthorizationContext> operatorToken(
            SagaRuntimeProperties properties
    ) {
        return (authentication, context) ->
                new AuthorizationDecision(isOperatorToken(authentication, properties));
    }

    /**
     * Checks if the authentication has a valid BFF service token for Saga.
     *
     * <p>The token must have the Saga service audience, trusted BFF client id,
     * and Saga invoke scope.
     *
     * @param authentication the current authentication supplier
     * @param properties Saga runtime properties
     * @return {@code true} when the token is a valid BFF service token
     */
    private static boolean isBffServiceToken(
            Supplier<Authentication> authentication,
            SagaRuntimeProperties properties
    ) {
        Jwt jwt = jwtFrom(authentication);
        if (jwt == null) {
            return false;
        }

        return JwtClaimSetReader.hasAudience(jwt, properties.keycloak().serviceAudience())
                && properties.keycloak().trustedBffClientId().equals(jwt.getClaimAsString("azp"))
                && JwtClaimSetReader.scopes(jwt).contains(SAGA_INVOKE_SCOPE);
    }

    /**
     * Checks if the authentication has a valid operator token.
     *
     * <p>The token must have the operator audience, a subject,
     * the operations role, and the manual read scope.
     *
     * @param authentication the current authentication supplier
     * @param properties Saga runtime properties
     * @return {@code true} when the token is a valid operator token
     */
    private static boolean isOperatorToken(
            Supplier<Authentication> authentication,
            SagaRuntimeProperties properties
    ) {
        Jwt jwt = jwtFrom(authentication);
        if (jwt == null) {
            return false;
        }

        return JwtClaimSetReader.hasAudience(jwt, properties.keycloak().operatorAudience())
                && jwt.getSubject() != null
                && !jwt.getSubject().isBlank()
                && JwtClaimSetReader.roles(jwt).contains(OPERATIONS_ROLE)
                && JwtClaimSetReader.scopes(jwt).contains(MANUAL_READ_SCOPE);
    }

    /**
     * Gets the JWT from the current authentication.
     *
     * <p>If the authentication is not a JWT authentication, this method
     * returns {@code null}. This makes the authorization rule fail closed.
     *
     * @param authentication the current authentication supplier
     * @return the JWT, or {@code null} when no JWT is available
     */
    private static Jwt jwtFrom(Supplier<Authentication> authentication) {
        Authentication value = authentication.get();
        if (!(value instanceof JwtAuthenticationToken jwtAuthenticationToken)) {
            return null;
        }
        return jwtAuthenticationToken.getToken();
    }
}