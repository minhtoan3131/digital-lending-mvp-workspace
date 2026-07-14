package com.digitalbank.lending.bff.platform.security;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import java.time.Instant;
import java.util.List;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

public final class SecurityTestUtils {

    private SecurityTestUtils() {
    }

    public static RequestPostProcessor validCustomerJwt() {
        return validCustomerJwt("lending.dashboard.read");
    }


    /**
     * Creates a valid Customer JWT for protected API tests.
     *
     * <p>The request needs this token to pass BFF security.
     *
     * @return a request post processor with a valid customer JWT
     */
    public static RequestPostProcessor validCustomerJwt(String scope) {
        return jwt().jwt(jwt -> jwt
                        .issuer("http://127.0.0.1:8446/realms/digital-lending-mvp")
                        .audience(List.of("lending-bff-gateway"))
                        .subject("customer-user-001")
                        .claim("cifCode", "CIF000001")
                        .claim("primaryAccountRef", "ACC-000001")
                        .claim("scope", scope)
                        .issuedAt(Instant.now())
                        .expiresAt(Instant.now().plusSeconds(300))
                )
                .authorities(new SimpleGrantedAuthority("SCOPE_" + scope));
    }
}
