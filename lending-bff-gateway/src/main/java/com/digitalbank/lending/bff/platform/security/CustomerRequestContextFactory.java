package com.digitalbank.lending.bff.platform.security;

import com.digitalbank.lending.bff.foundation.context.CustomerIdentity;
import com.digitalbank.lending.bff.foundation.context.RequestContext;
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
 * <p>It also reads {@code X-Correlation-ID} from the HTTP request.
 * If the header is missing or invalid, it creates a new UUID.
 *
 * <p>A full correlation filter
 * will be added later.
 */

@Component
public final class CustomerRequestContextFactory {

    private static final String CORRELATION_ID_HEADER = "X-Correlation-ID";

    private final Clock clock;

    CustomerRequestContextFactory(Clock clock) {
        this.clock = clock;
    }

    public RequestContext create(JwtAuthenticationToken authentication, HttpServletRequest request) {
        Jwt jwt = authentication.getToken();

        CustomerIdentity customerIdentity = new CustomerIdentity(
                jwt.getSubject(),
                jwt.getClaimAsString("cifCode"),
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

    private static String resolveCorrelationId(HttpServletRequest request) {
        String rawValue = request.getHeader(CORRELATION_ID_HEADER);
        if (rawValue != null) {
            try {
                return UUID.fromString(rawValue).toString();
            } catch (IllegalArgumentException ignored) {
                // TODO: sẽ chuẩn hóa filter correlation đầy đủ sau
            }
        }
        return UUID.randomUUID().toString();
    }
}