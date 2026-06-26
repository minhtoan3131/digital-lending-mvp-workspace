package com.digitalbank.lending.bff.platform.security.diagnostic;

import com.digitalbank.lending.bff.foundation.context.RequestContext;
import com.digitalbank.lending.bff.platform.security.CustomerRequestContextFactory;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Provides a local and test endpoint to check customer security context.
 *
 * <p>This controller is only active in the {@code local} and {@code test}
 * profiles. It is not a business API.
 *
 * <p>The endpoint shows the customer subject, masked CIF code, scopes,
 * correlation ID, and request time. It does not return the raw JWT.
 *
 * <p>This is used to prove that BFF can read a checked Customer JWT and
 * create a request context.
 */

@RestController
@Profile({"local", "test"})
final class CustomerSecurityDiagnosticController {

    private final CustomerRequestContextFactory requestContextFactory;

    CustomerSecurityDiagnosticController(CustomerRequestContextFactory requestContextFactory) {
        this.requestContextFactory = requestContextFactory;
    }

    @GetMapping("/api/v1/_security/customer-context")
    CustomerContextResponse getCustomerContext(
            JwtAuthenticationToken authentication,
            HttpServletRequest request
    ) {
        RequestContext context = requestContextFactory.create(authentication, request);

        return new CustomerContextResponse(
                context.customerIdentity().subject(),
                maskCifCode(context.customerIdentity().cifCode()),
                context.customerIdentity().scopes().stream().sorted().toList(),
                context.correlationId(),
                context.requestTime()
        );
    }

    private static String maskCifCode(String cifCode) {
        if (cifCode == null || cifCode.length() <= 5) {
            return "****";
        }

        String prefix = cifCode.substring(0, Math.min(3, cifCode.length()));
        String suffix = cifCode.substring(cifCode.length() - 2);
        return prefix + "****" + suffix;
    }

    record CustomerContextResponse(
            String subject,
            String cifCodeMasked,
            List<String> scopes,
            String correlationId,
            Instant requestTime
    ) {
    }
}