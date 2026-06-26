package com.digitalbank.lending.bff.platform.security;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.stereotype.Component;

/**
 * Converts a Customer JWT to a Spring Security authentication object.
 *
 * <p>This class reads the {@code scope} claim from the JWT.
 * Each scope is changed to a Spring authority with the {@code SCOPE_} prefix.
 *
 * <p>Example: {@code lending.dashboard.read} becomes
 * {@code SCOPE_lending.dashboard.read}.
 *
 * <p>Spring Security uses these authorities to check API access rules.
 * For example, an endpoint can require {@code SCOPE_lending.dashboard.read}.
 */

@Component
final class CustomerJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final JwtGrantedAuthoritiesConverter scopesConverter;

    CustomerJwtAuthenticationConverter() {
        this.scopesConverter = new JwtGrantedAuthoritiesConverter();
        this.scopesConverter.setAuthoritiesClaimName("scope");
        this.scopesConverter.setAuthorityPrefix("SCOPE_");
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        return new JwtAuthenticationToken(jwt, scopesConverter.convert(jwt), jwt.getSubject());
    }
}