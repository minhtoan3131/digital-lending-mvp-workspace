package com.digitalbank.lending.simulator.platform.security.jwt;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Maps scopes and the authorized party to Spring Security authorities. It does not decide
 * whether a token is valid. The authorities are technical values, not customer identity.
 */
public final class SimulatorJwtGrantedAuthoritiesConverter
        implements Converter<Jwt, Collection<GrantedAuthority>> {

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