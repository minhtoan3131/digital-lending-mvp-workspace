package com.digitalbank.lending.bff.platform.security;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.stereotype.Component;

/**
 * Converts each {@code scope} claim of a Customer JWT to an authority with the {@code SCOPE_}
 * prefix.
 * Example: {@code lending.dashboard.read} becomes {@code SCOPE_lending.dashboard.read}.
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