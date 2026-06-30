package com.digitalbank.lending.saga.platform.security;

import com.digitalbank.lending.saga.platform.security.jwt.JwtClaimSetReader;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

/**
 * Converts a JWT to a Saga authentication object.
 *
 * <p>This converter is used by Spring Security after the JWT is checked.
 * It reads scopes and roles from the token and changes them to Spring
 * authorities.
 *
 * <p>Scopes are converted to authorities with the {@code SCOPE_} prefix.
 * Roles are converted to authorities with the {@code ROLE_} prefix.
 *
 * <p>The principal name is taken from {@code sub}. If {@code sub} is missing,
 * this class uses {@code azp}. If both are missing, it uses {@code jwt}.
 */
final class SagaJwtAuthenticationConverter implements Converter<Jwt, JwtAuthenticationToken> {

    private final JwtGrantedAuthoritiesConverter scopeConverter = new JwtGrantedAuthoritiesConverter();

    /**
     * Converts the JWT to Spring Security authentication.
     *
     * <p>This method keeps scope authorities from Spring Security.
     * It also adds role authorities from the token roles claim.
     *
     * @param jwt the checked JWT
     * @return the authentication object used by Spring Security
     */
    @Override
    public JwtAuthenticationToken convert(Jwt jwt) {
        Set<GrantedAuthority> authorities = new LinkedHashSet<>();

        Collection<GrantedAuthority> scopeAuthorities = scopeConverter.convert(jwt);
        if (scopeAuthorities != null) {
            authorities.addAll(scopeAuthorities);
        }

        JwtClaimSetReader.roles(jwt).stream()
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .forEach(authorities::add);

        return new JwtAuthenticationToken(jwt, authorities, principalName(jwt));
    }

    /**
     * Gets the principal name from the JWT.
     *
     * <p>For Operator tokens, the subject is normally used.
     * For Service tokens, {@code azp} can be used when subject is missing.
     *
     * @param jwt the checked JWT
     * @return the principal name
     */
    private static String principalName(Jwt jwt) {
        String subject = jwt.getSubject();
        if (subject != null && !subject.isBlank()) {
            return subject;
        }

        String authorizedParty = jwt.getClaimAsString("azp");
        if (authorizedParty != null && !authorizedParty.isBlank()) {
            return authorizedParty;
        }

        return "jwt";
    }
}