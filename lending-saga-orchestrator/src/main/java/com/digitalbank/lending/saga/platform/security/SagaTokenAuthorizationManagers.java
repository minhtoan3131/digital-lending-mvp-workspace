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
 * Authorization rules for the Saga token types.
 *
 * <p>Internal APIs need the trusted BFF service token. Operations APIs need an operator token. The
 * JWT signature, issuer and expiry are checked earlier by the Resource Server.</p>
 */
final class SagaTokenAuthorizationManagers {

    static final String SAGA_INVOKE_SCOPE = "lending.saga.invoke";

    static final String MANUAL_READ_SCOPE = "lending.manual.read";

    static final String OPERATIONS_ROLE = "LENDING_OPERATIONS";

    private SagaTokenAuthorizationManagers() {
    }

    /**
     * The token must have the Saga audience, the trusted BFF client and the Saga invoke scope.
     */
    static AuthorizationManager<RequestAuthorizationContext> bffServiceToken(
            SagaRuntimeProperties properties
    ) {
        return (authentication, context) ->
                new AuthorizationDecision(isBffServiceToken(authentication, properties));
    }

    /**
     * The token must have the operator audience, a subject, the operations role and the manual read
     * scope.
     */
    static AuthorizationManager<RequestAuthorizationContext> operatorToken(
            SagaRuntimeProperties properties
    ) {
        return (authentication, context) ->
                new AuthorizationDecision(isOperatorToken(authentication, properties));
    }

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
     * Returns {@code null} when the authentication is not a JWT, so the rule fails closed.
     */
    private static Jwt jwtFrom(Supplier<Authentication> authentication) {
        Authentication value = authentication.get();
        if (!(value instanceof JwtAuthenticationToken jwtAuthenticationToken)) {
            return null;
        }
        return jwtAuthenticationToken.getToken();
    }
}