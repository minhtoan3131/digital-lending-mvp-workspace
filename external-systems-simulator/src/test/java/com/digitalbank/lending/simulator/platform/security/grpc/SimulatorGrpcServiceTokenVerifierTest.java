package com.digitalbank.lending.simulator.platform.security.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

import com.digitalbank.lending.simulator.platform.security.SimulatorServiceIdentity;
import com.digitalbank.lending.simulator.platform.security.SimulatorServiceIdentityFactory;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

@ExtendWith(MockitoExtension.class)
class SimulatorGrpcServiceTokenVerifierTest {

    @Mock
    private JwtDecoder jwtDecoder;

    @Mock
    private SimulatorServiceIdentityFactory identityFactory;

    @Test
    void verifyAuthorizationHeader_ShouldReturnServiceIdentity_WhenBearerTokenIsValid() {
        Jwt jwt = Jwt.withTokenValue("raw-token")
                .header("alg", "RS256")
                .claim("azp", "lending-saga-orchestrator")
                .claim("scope", "simulator.fee.invoke")
                .build();

        SimulatorServiceIdentity identity = new SimulatorServiceIdentity(
                "lending-saga-orchestrator",
                List.of("simulator.fee.invoke")
        );

        given(jwtDecoder.decode("raw-token")).willReturn(jwt);
        given(identityFactory.from(jwt)).willReturn(identity);

        SimulatorGrpcServiceTokenVerifier verifier = new SimulatorGrpcServiceTokenVerifier(
                jwtDecoder,
                identityFactory
        );

        SimulatorServiceIdentity result = verifier.verifyAuthorizationHeader("Bearer raw-token");

        assertThat(result).isEqualTo(identity);
        then(jwtDecoder).should().decode("raw-token");
        then(identityFactory).should().from(jwt);
    }

    @Test
    void verifyAuthorizationHeader_ShouldRejectRequest_WhenAuthorizationHeaderIsMissing() {
        SimulatorGrpcServiceTokenVerifier verifier = new SimulatorGrpcServiceTokenVerifier(
                jwtDecoder,
                identityFactory
        );

        assertThatThrownBy(() -> verifier.verifyAuthorizationHeader(null))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Authorization header is required");
    }

    @Test
    void verifyAuthorizationHeader_ShouldRejectRequest_WhenAuthorizationHeaderIsNotBearer() {
        SimulatorGrpcServiceTokenVerifier verifier = new SimulatorGrpcServiceTokenVerifier(
                jwtDecoder,
                identityFactory
        );

        assertThatThrownBy(() -> verifier.verifyAuthorizationHeader("Basic abc"))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Bearer token is required");
    }
}
