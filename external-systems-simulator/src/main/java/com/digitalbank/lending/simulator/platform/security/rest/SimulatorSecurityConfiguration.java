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
 * REST security configuration for the Simulator.
 *
 * <p>This configuration makes the Simulator act as a JWT Resource Server for
 * REST requests.
 *
 * <p>The main purpose is to protect Simulator provider boundaries before real
 * provider endpoints are added. Only Service Tokens with the correct audience
 * and supported simulator scopes can access protected Simulator endpoints.
 *
 * <p>Health endpoints stay public so local readiness checks can still work
 * without a token.
 *
 * <p>This configuration does not create provider behavior. It also does not
 * expose seed, fault profile, or journal administration through HTTP.
 */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(SimulatorSecurityProperties.class)
class SimulatorSecurityConfiguration {

    /**
     * Defines the REST security rules for the Simulator.
     *
     * <p>The Simulator is stateless. It does not use HTTP sessions, and it does
     * not accept unsafe public access to protected Simulator paths.
     *
     * @param http the Spring Security HTTP builder
     * @param properties the Simulator security configuration
     * @param authenticationEntryPoint the handler for unauthenticated requests
     * @param accessDeniedHandler the handler for forbidden requests
     * @return the Simulator security filter chain
     * @throws Exception when the security filter chain cannot be built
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
     * Creates the JWT decoder used by the Simulator.
     *
     * <p>The decoder validates the issuer through the default Spring validator
     * and adds a Simulator audience check.
     *
     * <p>The bean is only created when no other {@link JwtDecoder} is already
     * provided. This keeps tests free to replace the decoder when needed.
     *
     * @param properties the Simulator security configuration
     * @return the JWT decoder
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

    /**
     * Creates the JWT authentication converter for Simulator REST security.
     *
     * <p>The converter maps token scopes and authorized party into Spring
     * Security authorities.
     *
     * @return the JWT authentication converter
     */
    private JwtAuthenticationConverter simulatorJwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new SimulatorJwtGrantedAuthoritiesConverter());
        return converter;
    }
}
