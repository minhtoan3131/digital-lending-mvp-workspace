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

import com.digitalbank.lending.saga.platform.error.InternalLoanApplicationSecurityErrorHandler;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;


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


    /**
     * Opens only the exact internal read/sign routes to the trusted BFF.
     *
     * <p>The same matchers select the new security error contract. Other
     * methods, child paths, and existing endpoints keep their old rules.</p>
     */
    @Bean
    SecurityFilterChain sagaSecurityFilterChain(
            HttpSecurity http,
            SagaRuntimeProperties properties,
            SagaAuthenticationEntryPoint authenticationEntryPoint,
            SagaAccessDeniedHandler accessDeniedHandler,
            InternalLoanApplicationSecurityErrorHandler loanApplicationErrors) throws Exception {
        var paths = PathPatternRequestMatcher.withDefaults();
        RequestMatcher readOrSign = new OrRequestMatcher(
                paths.matcher(HttpMethod.GET,
                        "/internal/v1/loan-applications/{loanApplicationId}"),
                paths.matcher(HttpMethod.POST,
                        "/internal/v1/loan-applications/{loanApplicationId}/contract-signatures"));

        AuthenticationEntryPoint entryPoint = (request, response, exception) -> {
            if (readOrSign.matches(request)) {
                loanApplicationErrors.commence(request, response, exception);
            } else {
                authenticationEntryPoint.commence(request, response, exception);
            }
        };
        AccessDeniedHandler deniedHandler = (request, response, exception) -> {
            if (readOrSign.matches(request)) {
                loanApplicationErrors.handle(request, response, exception);
            } else {
                accessDeniedHandler.handle(request, response, exception);
            }
        };

        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(deniedHandler))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                        .requestMatchers("/internal/v1/_security/service-context")
                        .access(SagaTokenAuthorizationManagers.bffServiceToken(properties))
                        .requestMatchers("/operations/v1/_security/operator-context")
                        .access(SagaTokenAuthorizationManagers.operatorToken(properties))
                        .requestMatchers(HttpMethod.POST, "/internal/v1/loan-applications")
                        .access(SagaTokenAuthorizationManagers.bffServiceToken(properties))
                        .requestMatchers(readOrSign)
                        .access(SagaTokenAuthorizationManagers.bffServiceToken(properties))
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(deniedHandler)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(
                                new SagaJwtAuthenticationConverter())))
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