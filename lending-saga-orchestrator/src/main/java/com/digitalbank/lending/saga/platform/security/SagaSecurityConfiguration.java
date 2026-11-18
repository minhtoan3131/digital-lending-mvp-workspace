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
 * Configures HTTP security for the Saga.
 *
 * <p>The Saga is an OAuth2 Resource Server. Internal endpoints need a trusted BFF service token.
 * Operations endpoints need an operator token. Customer tokens are not accepted. Health endpoints
 * are public. All other endpoints are denied. Failures use the standard error body with the
 * {@code X-Correlation-ID} header.</p>
 */

@Configuration
class SagaSecurityConfiguration {


    /**
     * Opens only the exact internal application routes to the trusted BFF: read, sign and
     * confirm disbursement. The same matchers select the security error contract. Other methods,
     * child paths and endpoints keep their rules.
     */
    @Bean
    SecurityFilterChain sagaSecurityFilterChain(
            HttpSecurity http,
            SagaRuntimeProperties properties,
            SagaAuthenticationEntryPoint authenticationEntryPoint,
            SagaAccessDeniedHandler accessDeniedHandler,
            InternalLoanApplicationSecurityErrorHandler loanApplicationErrors) throws Exception {
        var paths = PathPatternRequestMatcher.withDefaults();
        RequestMatcher applicationRoutes = new OrRequestMatcher(
                paths.matcher(HttpMethod.GET,
                        "/internal/v1/loan-applications/{loanApplicationId}"),
                paths.matcher(HttpMethod.POST,
                        "/internal/v1/loan-applications/{loanApplicationId}/contract-signatures"),
                paths.matcher(HttpMethod.POST,
                        "/internal/v1/loan-applications/{loanApplicationId}/disbursements"));

        AuthenticationEntryPoint entryPoint = (request, response, exception) -> {
            if (applicationRoutes.matches(request)) {
                loanApplicationErrors.commence(request, response, exception);
            } else {
                authenticationEntryPoint.commence(request, response, exception);
            }
        };
        AccessDeniedHandler deniedHandler = (request, response, exception) -> {
            if (applicationRoutes.matches(request)) {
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
                        .requestMatchers(applicationRoutes)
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