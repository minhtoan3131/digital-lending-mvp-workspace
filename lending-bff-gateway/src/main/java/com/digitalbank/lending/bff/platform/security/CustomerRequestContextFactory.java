package com.digitalbank.lending.bff.platform.security;

import com.digitalbank.lending.bff.foundation.context.CustomerIdentity;
import com.digitalbank.lending.bff.foundation.context.RequestContext;
import com.digitalbank.lending.bff.platform.correlation.CorrelationContext;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Creates a request context for a customer request.
 *
 * <p>This class reads the checked Customer JWT from Spring Security.
 * It creates a {@link CustomerIdentity} from the JWT subject, CIF code,
 * and scopes.
 *
 * <p>It also reads the correlation ID from the request attribute.
 * That attribute is set by the correlation filter before this class is used.
 *
 * <p>This class does not validate the JWT again. The JWT is already checked
 * by Spring Security before the request reaches application code.
 */
@Component
public final class CustomerRequestContextFactory {

    private final Clock clock;

    public CustomerRequestContextFactory(Clock clock) {
        this.clock = clock;
    }

    /**
     * Creates a request context from the current authentication and request.
     *
     * <p>The authentication must already be checked by Spring Security.
     * This method only maps token data and request data to a BFF context.
     *
     * @param authentication the checked customer authentication
     * @param request the current HTTP request
     * @return the request context for application code
     */
    public RequestContext create(JwtAuthenticationToken authentication, HttpServletRequest request) {
        Jwt jwt = authentication.getToken();

        CustomerIdentity customerIdentity = new CustomerIdentity(
                jwt.getSubject(),
                jwt.getClaimAsString("cifCode"),
                jwt.getClaimAsString("primaryAccountRef"),
                extractScopes(jwt)
        );

        return new RequestContext(
                resolveCorrelationId(request),
                Instant.now(clock),
                customerIdentity
        );
    }

    /**
     * Reads customer scopes from the JWT.
     *
     * <p>The {@code scope} claim is a text value. It can contain many scopes
     * separated by spaces.
     *
     * @param jwt the customer JWT
     * @return the set of scopes from the JWT
     */
    private static Set<String> extractScopes(Jwt jwt) {
        String scope = jwt.getClaimAsString("scope");
        if (scope == null || scope.isBlank()) {
            return Set.of();
        }

        return new LinkedHashSet<>(Arrays.asList(scope.split("\\s+")));
    }

    /**
     * Gets the correlation ID for this request.
     *
     * <p>The normal source is the request attribute set by the correlation
     * filter. If the attribute is missing, this method creates a new UUID
     * as a safe fallback.
     *
     * @param request the current HTTP request
     * @return the correlation ID for this request
     */
    private static String resolveCorrelationId(HttpServletRequest request) {
        Object value = request.getAttribute(CorrelationContext.REQUEST_ATTRIBUTE);
        if (value instanceof String correlationId && !correlationId.isBlank()) {
            return correlationId;
        }

        return UUID.randomUUID().toString();
    }
}
