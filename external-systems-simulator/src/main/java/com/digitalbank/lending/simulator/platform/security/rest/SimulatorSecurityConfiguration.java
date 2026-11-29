package com.digitalbank.lending.simulator.platform.security.rest;

import com.digitalbank.lending.simulator.platform.security.SimulatorSecurityProperties;
import com.digitalbank.lending.simulator.platform.security.jwt.SimulatorJwtAudienceValidator;
import com.digitalbank.lending.simulator.platform.security.jwt.SimulatorJwtGrantedAuthoritiesConverter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoders;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Configures stateless JWT security for Simulator REST provider endpoints.
 *
 * <p>Health endpoints remain public for local readiness checks. CRM and Core
 * provider endpoints require their exact service scopes. DMS upload requires
 * both {@code simulator.dms.write} and the trusted BFF client authority, which
 * prevents another service client such as Saga from uploading documents.</p>
 *
 * <p>All unmatched requests are denied. Administrative seed, fault, and
 * journal operations are not exposed through this security boundary.</p>
 */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(SimulatorSecurityProperties.class)
class SimulatorSecurityConfiguration {

    /**
     * Stateless: no HTTP session and no public access to protected paths.
     */
    @Bean
    SecurityFilterChain simulatorSecurityFilterChain(
            HttpSecurity http,
            SimulatorSecurityProperties properties,
            SimulatorAuthenticationEntryPoint authenticationEntryPoint,
            SimulatorAccessDeniedHandler accessDeniedHandler
    ) throws Exception {
        String[] supportedScopeAuthorities = properties.supportedScopes()
                .stream()
                .map(scope -> "SCOPE_" + scope)
                .toArray(String[]::new);

        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                        .requestMatchers(HttpMethod.GET, "/simulator/v1/crm/customer-records/**")
                        .hasAuthority("SCOPE_simulator.crm.read")
                        .requestMatchers(HttpMethod.GET, "/simulator/v1/core/accounts/*/balances")
                        .hasAuthority("SCOPE_simulator.core.balance.read")
                        .requestMatchers(HttpMethod.POST, "/simulator/v1/dms/objects")
                        .access(AuthorizationManagers.allOf(
                                AuthorityAuthorizationManager.hasAuthority(
                                        "SCOPE_simulator.dms.write"
                                ),
                                AuthorityAuthorizationManager.hasAuthority(
                                        "CLIENT_" + properties.trustedBffClientId()
                                )
                        ))
                        .requestMatchers(HttpMethod.POST, "/simulator/v1/core/transactions")
                        .hasAuthority("SCOPE_simulator.core.disburse")
                        .requestMatchers(HttpMethod.GET, "/simulator/v1/core/transactions/*")
                        .hasAuthority("SCOPE_simulator.core.status.read")
                        .requestMatchers(HttpMethod.POST, "/simulator/v1/aml/screening-cases")
                        .access(AuthorizationManagers.allOf(
                                AuthorityAuthorizationManager.hasAuthority(
                                        "SCOPE_simulator.aml.invoke"
                                ),
                                AuthorityAuthorizationManager.hasAuthority(
                                        "CLIENT_" + properties.trustedSagaClientId()
                                )
                        ))
                        .requestMatchers(HttpMethod.POST, "/simulator/v1/cic/credit-reports")
                        .access(AuthorizationManagers.allOf(
                                AuthorityAuthorizationManager.hasAuthority(
                                        "SCOPE_simulator.cic.invoke"
                                ),
                                AuthorityAuthorizationManager.hasAuthority(
                                        "CLIENT_" + properties.trustedSagaClientId()
                                )
                        ))
                        .requestMatchers(HttpMethod.POST, "/simulator/v1/ekyc/verification-cases")
                        .access(AuthorizationManagers.allOf(
                                AuthorityAuthorizationManager.hasAuthority(
                                        "SCOPE_simulator.ekyc.invoke"
                                ),
                                AuthorityAuthorizationManager.hasAuthority(
                                        "CLIENT_" + properties.trustedSagaClientId()
                                )
                        ))
                        .requestMatchers(HttpMethod.GET, "/simulator/v1/_security/service-context")
                        .hasAnyAuthority(supportedScopeAuthorities)
                        .anyRequest().denyAll()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(simulatorJwtAuthenticationConverter()))
                        .authenticationEntryPoint(authenticationEntryPoint)
                )
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                );

        return http.build();
    }

    /**
     * Validates the issuer with the default validator and adds the Simulator audience check.
     * It is created only when no other {@link JwtDecoder} exists, so tests can replace it.
     */
    @Bean
    @ConditionalOnMissingBean(JwtDecoder.class)
    JwtDecoder simulatorJwtDecoder(SimulatorSecurityProperties properties) {
        NimbusJwtDecoder decoder = JwtDecoders.fromIssuerLocation(properties.issuerUri());

        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(properties.issuerUri()),
                new SimulatorJwtAudienceValidator(properties.audience())
        );

        decoder.setJwtValidator(validator);
        return decoder;
    }

    private JwtAuthenticationConverter simulatorJwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new SimulatorJwtGrantedAuthoritiesConverter());
        return converter;
    }
}
