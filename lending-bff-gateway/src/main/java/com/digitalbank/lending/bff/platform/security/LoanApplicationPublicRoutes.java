package com.digitalbank.lending.bff.platform.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Defines the exact public application routes with the VS-06 security contract.
 *
 * <p>Security rules, security errors, and correlation handling share these
 * matchers. A path variable matches one segment, not arbitrary child paths.
 * Invalid IDs still match the route so the web boundary can return HTTP 400.</p>
 */
public final class LoanApplicationPublicRoutes {

    public static final String READ_PATH = "/api/v1/loan-applications/{loanApplicationId}";
    public static final RequestMatcher READ = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.GET, READ_PATH);

    private LoanApplicationPublicRoutes() {
    }

    /** Selects only routes that use the new public security and correlation rules. */
    public static boolean matches(HttpServletRequest request) {
        return READ.matches(request);
    }
}
