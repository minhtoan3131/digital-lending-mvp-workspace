package com.digitalbank.lending.simulator.platform.security.grpc;

import com.digitalbank.lending.simulator.platform.security.SimulatorServiceIdentity;
import com.digitalbank.lending.simulator.platform.security.SimulatorServiceIdentityFactory;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.stereotype.Component;

@Component
public class SimulatorGrpcServiceTokenVerifier {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtDecoder jwtDecoder;
    private final SimulatorServiceIdentityFactory identityFactory;

    public SimulatorGrpcServiceTokenVerifier(
            JwtDecoder jwtDecoder,
            SimulatorServiceIdentityFactory identityFactory
    ) {
        this.jwtDecoder = jwtDecoder;
        this.identityFactory = identityFactory;
    }

    public SimulatorServiceIdentity verifyAuthorizationHeader(String authorizationHeader) {
        if (authorizationHeader == null || authorizationHeader.isBlank()) {
            throw new BadCredentialsException("Authorization header is required");
        }

        if (!authorizationHeader.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            throw new BadCredentialsException("Bearer token is required");
        }

        String tokenValue = authorizationHeader.substring(BEARER_PREFIX.length()).trim();
        if (tokenValue.isBlank()) {
            throw new BadCredentialsException("Bearer token is required");
        }

        Jwt jwt = jwtDecoder.decode(tokenValue);
        return identityFactory.from(jwt);
    }
}
