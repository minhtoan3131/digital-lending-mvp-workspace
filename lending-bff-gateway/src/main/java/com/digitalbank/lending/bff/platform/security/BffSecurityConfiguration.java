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

import com.digitalbank.lending.bff.platform.error.LoanApplicationSecurityErrorHandler;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * Configures security for the BFF service.
 *
 * <p>The BFF works as an OAuth2 Resource Server and validates Customer JWT
 * tokens received through the {@code Authorization} header.</p>
 *
 * <p>Health and info endpoints are public. Customer APIs require their exact
 * business scopes. Loan application submission requires
 * {@code lending.application.submit}. Other methods, child paths, and
 * unmatched endpoints remain denied by default.</p>
 *
 * <p>The configured authentication and access-denied handlers return the BFF
 * error contract and preserve {@code X-Correlation-ID}.</p>
 */
@Configuration
@EnableMethodSecurity
class BffSecurityConfiguration {

    private static final String CUSTOMER_CONTEXT_SCOPE = "SCOPE_lending.dashboard.read";

    private static final String DOCUMENT_UPLOAD_SCOPE = "SCOPE_lending.document.upload";
    private static final String APPLICATION_SUBMIT_SCOPE = "SCOPE_lending.application.submit";

    /**
     * Opens each customer operation only to its exact scope and HTTP route.
     * New application routes use their own security error contract.
     */
    @Bean
    SecurityFilterChain bffSecurityFilterChain(
            HttpSecurity http,
            CustomerJwtAuthenticationConverter customerJwtAuthenticationConverter,
            BffAuthenticationEntryPoint authenticationEntryPoint,
            BffAccessDeniedHandler accessDeniedHandler,
            LoanApplicationSecurityErrorHandler loanApplicationErrors) throws Exception {
        AuthenticationEntryPoint entryPoint = (request, response, exception) -> {
            if (LoanApplicationPublicRoutes.matches(request)) {
                loanApplicationErrors.commence(request, response, exception);
            } else {
                authenticationEntryPoint.commence(request, response, exception);
            }
        };
        AccessDeniedHandler deniedHandler = (request, response, exception) -> {
            if (LoanApplicationPublicRoutes.matches(request)) {
                loanApplicationErrors.handle(request, response, exception);
            } else {
                accessDeniedHandler.handle(request, response, exception);
            }
        };

        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                        .requestMatchers("/api/v1/dashboard").hasAuthority(CUSTOMER_CONTEXT_SCOPE)
                        .requestMatchers("/api/v1/_security/customer-context")
                        .hasAuthority(CUSTOMER_CONTEXT_SCOPE)
                        .requestMatchers(HttpMethod.POST, "/api/v1/documents")
                        .hasAuthority(DOCUMENT_UPLOAD_SCOPE)
                        .requestMatchers(HttpMethod.POST, "/api/v1/loan-applications")
                        .hasAuthority(APPLICATION_SUBMIT_SCOPE)
                        .requestMatchers(LoanApplicationPublicRoutes.READ)
                        .hasAuthority("SCOPE_lending.application.read")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(deniedHandler)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(
                                customerJwtAuthenticationConverter)))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(deniedHandler))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .build();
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
