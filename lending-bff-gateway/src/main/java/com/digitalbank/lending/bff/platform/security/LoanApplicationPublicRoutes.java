package com.digitalbank.lending.bff.platform.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * The exact public application routes. Security rules, security errors and correlation handling
 * share these matchers. A path variable matches one segment only. An invalid ID still matches, so
 * the
 * web layer can return HTTP 400.
 */
public final class LoanApplicationPublicRoutes {

    public static final String READ_PATH = "/api/v1/loan-applications/{loanApplicationId}";
    public static final RequestMatcher READ = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.GET, READ_PATH);

    public static final String SIGN_PATH = READ_PATH + "/contract-signatures";
    public static final RequestMatcher SIGN = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.POST, SIGN_PATH);

    public static final String DISBURSEMENT_PATH = READ_PATH + "/disbursements";
    public static final RequestMatcher DISBURSEMENT = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.POST, DISBURSEMENT_PATH);

    private LoanApplicationPublicRoutes() {
    }

    public static boolean matches(HttpServletRequest request) {
        return READ.matches(request) || SIGN.matches(request) || DISBURSEMENT.matches(request);
    }
}
