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
 * Provides protected Saga security diagnostic endpoints.
 *
 * <p>This controller is only active in the {@code local} and {@code test}
 * profiles. It is not a business API.
 *
 * <p>The service endpoint shows the checked service identity from a BFF
 * service token.
 *
 * <p>The operator endpoint shows the checked operator identity from an
 * operator token.
 *
 * <p>The responses do not return the raw JWT or other sensitive token data.
 */
@RestController
@Profile({"local", "test"})
final class SagaSecurityDiagnosticController {

    /**
     * Returns the service identity for an internal caller.
     *
     * <p>The endpoint is used to prove that Saga accepts a trusted BFF
     * service token and can read the service scopes.
     *
     * @param authentication the checked JWT authentication
     * @return the safe service context response
     */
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

    /**
     * Returns the operator identity for an operations caller.
     *
     * <p>The endpoint is used to prove that Saga accepts an operator token
     * and can read the operator subject, roles, and scopes.
     *
     * @param authentication the checked JWT authentication
     * @return the safe operator context response
     */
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

    /**
     * Returns values in stable sorted order.
     *
     * <p>This makes the response easy to check in tests.
     *
     * @param values the values to sort
     * @return the sorted values
     */
    private static List<String> sorted(Iterable<String> values) {
        return java.util.stream.StreamSupport.stream(values.spliterator(), false)
                .sorted()
                .toList();
    }
}