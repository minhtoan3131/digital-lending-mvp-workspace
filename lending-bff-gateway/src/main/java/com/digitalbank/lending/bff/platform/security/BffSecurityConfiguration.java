package com.digitalbank.lending.bff.platform.security;

import com.digitalbank.lending.bff.platform.runtime.BffRuntimeProperties;
import com.digitalbank.lending.bff.platform.security.jwt.BffAudienceJwtValidator;
import com.digitalbank.lending.bff.platform.security.jwt.CustomerRequiredClaimsJwtValidator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Configures security for the BFF service.
 *
 * <p>This class tells Spring Security how to protect HTTP APIs.
 * The BFF works as an OAuth2 Resource Server. It reads and checks
 * Customer JWT tokens from the {@code Authorization} header.
 *
 * <p>The health and info endpoints are public. The customer context
 * test endpoint needs the {@code lending.dashboard.read} scope.
 * All other endpoints are closed by default.
 *
 * <p>This class also creates the JWT decoder. The decoder checks the
 * issuer, audience, required customer claims, and the RS256 algorithm.
 */

@Configuration
@EnableMethodSecurity
class BffSecurityConfiguration {

    private static final String CUSTOMER_CONTEXT_SCOPE = "SCOPE_lending.dashboard.read";

    @Bean
    SecurityFilterChain bffSecurityFilterChain(
            HttpSecurity http,
            CustomerJwtAuthenticationConverter customerJwtAuthenticationConverter
    ) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                        .requestMatchers("/api/v1/_security/customer-context").hasAuthority(CUSTOMER_CONTEXT_SCOPE)
                        .anyRequest().denyAll()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(customerJwtAuthenticationConverter))
                )
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable);

        return http.build();
    }

    @Bean
    JwtDecoder jwtDecoder(BffRuntimeProperties properties) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder
                .withIssuerLocation(properties.keycloak().issuerUri())
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .build();

        OAuth2TokenValidator<Jwt> defaultValidator =
                JwtValidators.createDefaultWithIssuer(properties.keycloak().issuerUri());

        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(
                defaultValidator,
                new BffAudienceJwtValidator(properties.keycloak().audience()),
                new CustomerRequiredClaimsJwtValidator()
        );

        decoder.setJwtValidator(validator);
        return decoder;
    }
}