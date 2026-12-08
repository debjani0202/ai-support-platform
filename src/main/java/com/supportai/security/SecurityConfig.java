
package com.supportai.security;

import tools.jackson.databind.ObjectMapper;
import java.util.List;

import com.supportai.rate.RateLimitingFilter;
import com.supportai.user.entity.Role;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SecurityConfig {

    @Bean
    public ProxyAuthenticationFilter proxyAuthenticationFilter(
            @Value("${app.proxy.secret:}") String proxySecret,
            @Autowired(required = false) ObjectMapper objectMapper
    ) {
        return new ProxyAuthenticationFilter(proxySecret, objectMapper);
    }

    @Bean
    public FilterRegistrationBean<ProxyAuthenticationFilter> proxyAuthenticationFilterRegistration(
            ProxyAuthenticationFilter filter
    ) {
        FilterRegistrationBean<ProxyAuthenticationFilter> registration =
                new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            CorsConfigurationSource corsConfigurationSource,
            @Autowired(required = false) ProxyAuthenticationFilter proxyAuthenticationFilter,
            @Autowired(required = false) RateLimitingFilter rateLimitingFilter
    ) throws Exception {

        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource))

                .csrf(csrf -> csrf.disable())

                .sessionManagement(session -> session
                        .sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS))

                .authorizeHttpRequests(auth -> auth
                        // Public endpoints
                        .requestMatchers(
                                "/api/auth/register",
                                "/api/auth/login",
                                "/api/auth/refresh-token",
                                "/api/auth/logout",
                                "/api/auth/forgot-password",
                                "/api/auth/verify-reset-token",
                                "/api/auth/reset-password",
                                "/api/health",
                                "/actuator/health")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/ai/health")
                        .permitAll()

                        // Defense-in-depth: endpoint-level role restrictions
                        .requestMatchers(HttpMethod.POST, "/api/agent-requests")
                                .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.GET, "/api/agent-requests/me")
                                .authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/agent-requests/**")
                                .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/agent-requests/*/approve")
                                .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/agent-requests/*/reject")
                                .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/users/agents")
                                .hasAnyRole("ADMIN", "AGENT")
                        .requestMatchers(HttpMethod.GET, "/api/users/me")
                                .authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/users")
                                .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/users")
                                .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/users/*/role")
                                .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/tickets/*/assign")
                                .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/tickets/*")
                                .hasAnyRole("AGENT", "ADMIN")

                        // All other requests require authentication.
                        .anyRequest().authenticated())

                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt
                                .jwtAuthenticationConverter(
                                        jwtAuthenticationConverter())));

        if (proxyAuthenticationFilter != null) {
            http.addFilterBefore(
                    proxyAuthenticationFilter,
                    BearerTokenAuthenticationFilter.class
            );
        }

        if (rateLimitingFilter != null) {
            http.addFilterAfter(
                    rateLimitingFilter,
                    BearerTokenAuthenticationFilter.class
            );
        }

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins:http://localhost:5173,http://localhost:5174,http://localhost:5175,http://localhost:5176,http://localhost:4173}")
            List<String> allowedOrigins
    ) {
        List<String> validatedOrigins = allowedOrigins.stream()
                .map(String::trim)
                .toList();

        if (validatedOrigins.isEmpty()
                || validatedOrigins.stream().anyMatch(
                        origin -> origin.isBlank() || origin.equals("*"))) {
            throw new IllegalStateException(
                    "CORS allowed origins must contain explicit origins. "
                            + "Wildcard and blank origins are not allowed."
            );
        }

        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOrigins(validatedOrigins);
        configuration.setAllowCredentials(true);

        configuration.setAllowedMethods(List.of(
                "GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"
        ));

        configuration.setAllowedHeaders(List.of(
                "Authorization",
                "Content-Type",
                "Accept",
                "Origin",
                "X-Requested-With"
        ));

        configuration.setExposedHeaders(List.of("Content-Disposition"));

        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/**", configuration);

        return source;
    }

    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {

        JwtAuthenticationConverter converter =
                new JwtAuthenticationConverter();

        converter.setJwtGrantedAuthoritiesConverter(jwt -> {

            String role = jwt.getClaimAsString("role");

            if (role == null || role.isBlank()) {
                return List.of();
            }

            try {
                Role validatedRole = Role.valueOf(role);

                return List.of(
                        new SimpleGrantedAuthority(
                                "ROLE_" + validatedRole.name()));

            } catch (IllegalArgumentException exception) {
                return List.of();
            }
        });

        return converter;
    }
}
