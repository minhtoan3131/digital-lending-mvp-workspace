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
 * Creates the request context from the checked Customer JWT and the correlation ID attribute.
 * It does not validate the JWT again. Spring Security already did that.
 */
@Component
public final class CustomerRequestContextFactory {

    private final Clock clock;

    public CustomerRequestContextFactory(Clock clock) {
        this.clock = clock;
    }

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

    private static Set<String> extractScopes(Jwt jwt) {
        String scope = jwt.getClaimAsString("scope");
        if (scope == null || scope.isBlank()) {
            return Set.of();
        }

        return new LinkedHashSet<>(Arrays.asList(scope.split("\\s+")));
    }

    /**
     * Uses a new UUID as a fallback when the correlation filter did not set the attribute.
     */
    private static String resolveCorrelationId(HttpServletRequest request) {
        Object value = request.getAttribute(CorrelationContext.REQUEST_ATTRIBUTE);
        if (value instanceof String correlationId && !correlationId.isBlank()) {
            return correlationId;
        }

        return UUID.randomUUID().toString();
    }
}
