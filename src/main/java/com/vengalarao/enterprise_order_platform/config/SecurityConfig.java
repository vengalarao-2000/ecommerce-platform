package com.vengalarao.enterprise_order_platform.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import com.vengalarao.enterprise_order_platform.security.JwtAuthenticationFilter;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;

@Configuration
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    // Defining BCrypt Password Encoder as a bean so that later our AuthService can
    // simply inject this with private PasswordEncoder passwordEncoder rather than
    // using new BCryptPasswordEncoder.
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint((request, response, authException) -> {
                            System.out.println("AuthenticationEntryPoint triggered");
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            response.setContentType("application/json");
                            response.getWriter().write("""
                                    {
                                        "status": 401,
                                        "error": "Unauthroized",
                                        "message": "Authentication is required"
                                    }
                                    """);
                        })
                        .accessDeniedHandler((request, response, accessDeniedException) -> {
                            System.out.println("AccessDeniedException triggered");
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            // Gives below response body when this handler is triggered.
                            response.setContentType("application/json");
                            response.getWriter().write("""
                                    {
                                        "status": 403,
                                        "error": "Forbidden",
                                        "message": "%s"
                                    }
                                    """.formatted(accessDeniedException.getMessage()));
                        }))
                .authorizeHttpRequests(auth -> auth
                        // below two lines doesn't allow second error dispatch.
                        .dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.FORWARD)
                        .permitAll()
                        // permitAll() because registration endpoint is called before user is
                        // authenticated. Public URLs.
                        .requestMatchers("/api/auth/register",
                                "/api/auth/login")
                        .permitAll()
                        // Product Management - Admin Only (POST, PUT and DELETE on products)
                        // Authentication alone is not sufficient, user must also have ADMIN role in
                        // order to perform these actions.
                        .requestMatchers(HttpMethod.POST, "/api/products/**")
                        .hasRole("ADMIN")

                        .requestMatchers(HttpMethod.PUT, "/api/products/**")
                        .hasRole("ADMIN")

                        .requestMatchers(HttpMethod.DELETE, "/api/products/**")
                        .hasRole("ADMIN")

                        // For reading products, any authenticated (i.e having a valid JWT) user can
                        // access.
                        .requestMatchers(HttpMethod.GET, "/api/products/**")
                        .authenticated()

                        // Everything else require authentication for now.
                        .anyRequest().authenticated())
                // We need JWT authentication to happen before Spring reaches the standard
                // username/password auth filter.
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
