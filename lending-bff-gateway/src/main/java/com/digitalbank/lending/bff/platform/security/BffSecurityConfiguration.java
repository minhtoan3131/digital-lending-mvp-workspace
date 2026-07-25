package com.digitalbank.lending.bff.platform.security;

import com.digitalbank.lending.bff.platform.error.BffAccessDeniedHandler;
import com.digitalbank.lending.bff.platform.error.BffAuthenticationEntryPoint;
import com.digitalbank.lending.bff.platform.runtime.BffRuntimeProperties;
import com.digitalbank.lending.bff.platform.security.jwt.BffAudienceJwtValidator;
import com.digitalbank.lending.bff.platform.security.jwt.CustomerRequiredClaimsJwtValidator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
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
 * <p>This class also connects standard error handlers for {@code 401}
 * and {@code 403}. Those handlers return the BFF error response format
 * and include {@code X-Correlation-ID}.
 *
 * <p>This class also creates the JWT decoder. The decoder checks the
 * issuer, audience, required customer claims, and the RS256 algorithm.
 */
@Configuration
@EnableMethodSecurity
class BffSecurityConfiguration {

    private static final String CUSTOMER_CONTEXT_SCOPE = "SCOPE_lending.dashboard.read";

    private static final String DOCUMENT_UPLOAD_SCOPE = "SCOPE_lending.document.upload";


    /**
     * Creates the HTTP security rules for BFF.
     *
     * <p>The BFF does not use server session, form login, basic login,
     * or logout. Each request must bring its own Bearer token.
     *
     * <p>The configured error handlers make security errors use the same
     * response format as other BFF errors.
     *
     * @param http                               the Spring HTTP security builder
     * @param customerJwtAuthenticationConverter converter for customer JWT scopes
     * @param authenticationEntryPoint           handler for authentication failures
     * @param accessDeniedHandler                handler for access denied errors
     * @return the security filter chain for BFF
     * @throws Exception if Spring Security cannot build the filter chain
     */
    @Bean
    SecurityFilterChain bffSecurityFilterChain(
            HttpSecurity http,
            CustomerJwtAuthenticationConverter customerJwtAuthenticationConverter,
            BffAuthenticationEntryPoint authenticationEntryPoint,
            BffAccessDeniedHandler accessDeniedHandler
    ) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                        .requestMatchers("/api/v1/dashboard").hasAuthority(CUSTOMER_CONTEXT_SCOPE)
                        .requestMatchers("/api/v1/_security/customer-context").hasAuthority(CUSTOMER_CONTEXT_SCOPE)
                        .requestMatchers(HttpMethod.POST, "/api/v1/documents").hasAuthority(DOCUMENT_UPLOAD_SCOPE)
                        .anyRequest().denyAll()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(
                                customerJwtAuthenticationConverter
                        ))
                )
                .exceptionHandling(exceptionHandling -> exceptionHandling
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                )
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable);

        return http.build();
    }

    /**
     * Creates the JWT decoder for Customer JWT tokens.
     *
     * <p>The decoder gets public keys from the configured issuer.
     * It only accepts the RS256 algorithm. It also checks the issuer,
     * BFF audience, and required customer claims.
     *
     * @param properties BFF runtime properties
     * @return the JWT decoder used by Spring Security
     */
    @Bean
    @ConditionalOnMissingBean(JwtDecoder.class)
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
