package com.digitalbank.lending.saga.platform.security;

import com.digitalbank.lending.saga.platform.error.SagaAccessDeniedHandler;
import com.digitalbank.lending.saga.platform.error.SagaAuthenticationEntryPoint;
import com.digitalbank.lending.saga.platform.runtime.SagaRuntimeProperties;
import com.digitalbank.lending.saga.platform.security.jwt.SagaAudienceJwtValidator;
import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Configures HTTP security for the Saga service.
 *
 * <p>Saga works as an OAuth2 Resource Server. It reads JWT tokens from the
 * {@code Authorization} header and checks them before a protected endpoint
 * can be used.
 *
 * <p>Internal endpoints must use a trusted BFF service token.
 * Operations endpoints must use an operator token.
 *
 * <p>Authentication and authorization failures are returned with the
 * standard Saga error response body. The response also contains the
 * {@code X-Correlation-ID} header.
 *
 * <p>Health endpoints are public. All other endpoints are denied by default
 * in this phase.
 *
 * <p>This class does not accept Customer tokens for Saga APIs.
 */

@Configuration
class SagaSecurityConfiguration {


    @Bean
    SecurityFilterChain sagaSecurityFilterChain(
            HttpSecurity http,
            SagaRuntimeProperties properties,
            SagaAuthenticationEntryPoint authenticationEntryPoint,
            SagaAccessDeniedHandler accessDeniedHandler
    ) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .exceptionHandling(exceptionHandling -> exceptionHandling
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                )
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                        .requestMatchers("/internal/v1/_security/service-context")
                        .access(SagaTokenAuthorizationManagers.bffServiceToken(properties))
                        .requestMatchers("/operations/v1/_security/operator-context")
                        .access(SagaTokenAuthorizationManagers.operatorToken(properties))
                        .requestMatchers(HttpMethod.POST, "/internal/v1/loan-applications")
                        .access(SagaTokenAuthorizationManagers.bffServiceToken(properties))
                        .anyRequest().denyAll()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(new SagaJwtAuthenticationConverter()))
                )
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .build();
    }


    @Bean
    JwtDecoder sagaJwtDecoder(SagaRuntimeProperties properties) {
        NimbusJwtDecoder jwtDecoder = NimbusJwtDecoder
                .withIssuerLocation(properties.keycloak().issuerUri())
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .build();

        Set<String> allowedAudiences = java.util.stream.Stream.of(
                properties.keycloak().serviceAudience(),
                properties.keycloak().operatorAudience()
        ).collect(java.util.stream.Collectors.toSet());

        OAuth2TokenValidator<Jwt> validators = new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(properties.keycloak().issuerUri()),
                new SagaAudienceJwtValidator(allowedAudiences)
        );

        jwtDecoder.setJwtValidator(validators);
        return jwtDecoder;
    }
}