package com.digitalbank.lending.saga.platform.security.diagnostict;

import com.digitalbank.lending.saga.foundation.context.OperatorIdentity;
import com.digitalbank.lending.saga.foundation.context.ServiceIdentity;
import com.digitalbank.lending.saga.platform.security.jwt.JwtClaimSetReader;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Protected diagnostic endpoints that show the checked service or operator identity.
 *
 * <p>Only active in the {@code local} and {@code test} profiles. It is not a business API. It
 * never returns the raw JWT.</p>
 */
@RestController
@Profile({"local", "test"})
final class SagaSecurityDiagnosticController {

    @GetMapping("/internal/v1/_security/service-context")
    ServiceContextResponse serviceContext(JwtAuthenticationToken authentication) {
        Jwt jwt = authentication.getToken();

        ServiceIdentity identity = new ServiceIdentity(
                jwt.getClaimAsString("azp"),
                JwtClaimSetReader.scopes(jwt)
        );

        return new ServiceContextResponse(
                identity.authorizedParty(),
                sorted(identity.scopes())
        );
    }

    @GetMapping("/operations/v1/_security/operator-context")
    OperatorContextResponse operatorContext(JwtAuthenticationToken authentication) {
        Jwt jwt = authentication.getToken();

        OperatorIdentity identity = new OperatorIdentity(
                jwt.getSubject(),
                JwtClaimSetReader.roles(jwt),
                JwtClaimSetReader.scopes(jwt)
        );

        return new OperatorContextResponse(
                identity.subject(),
                sorted(identity.roles()),
                sorted(identity.scopes())
        );
    }

    private static List<String> sorted(Iterable<String> values) {
        return java.util.stream.StreamSupport.stream(values.spliterator(), false)
                .sorted()
                .toList();
    }
}