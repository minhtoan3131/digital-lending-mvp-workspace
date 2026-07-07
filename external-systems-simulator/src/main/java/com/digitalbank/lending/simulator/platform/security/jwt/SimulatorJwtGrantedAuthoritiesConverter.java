package com.digitalbank.lending.simulator.platform.security.jwt;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Converts Simulator JWT claims into Spring Security authorities.
 *
 * <p>This converter makes token data usable by Spring Security access rules.
 * Scopes become scope authorities, and the authorized party becomes a client
 * authority.
 *
 * <p>The converter does not decide whether a token is valid. It only maps
 * already available claim values into authorities that the REST security
 * configuration can check.
 *
 * <p>The generated authorities are technical security values. They must not be
 * treated as customer identity, provider behavior, or business state.
 */
public final class SimulatorJwtGrantedAuthoritiesConverter
        implements Converter<Jwt, Collection<GrantedAuthority>> {

    /**
     * Converts JWT claims into granted authorities.
     *
     * @param source the JWT to read
     * @return the granted authorities derived from the token
     */
    @Override
    public Collection<GrantedAuthority> convert(Jwt source) {
        List<GrantedAuthority> authorities = new ArrayList<>();

        for (String scope : SimulatorJwtClaimReader.scopes(source)) {
            authorities.add(new SimpleGrantedAuthority("SCOPE_" + scope));
        }

        String authorizedParty = SimulatorJwtClaimReader.authorizedParty(source);
        if (authorizedParty != null && !authorizedParty.isBlank()) {
            authorities.add(new SimpleGrantedAuthority("CLIENT_" + authorizedParty));
        }

        return authorities;
    }
}