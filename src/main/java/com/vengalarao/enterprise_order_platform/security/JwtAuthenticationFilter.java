package com.vengalarao.enterprise_order_platform.security;

import java.io.IOException;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.vengalarao.enterprise_order_platform.entity.User;
import com.vengalarao.enterprise_order_platform.repository.UserRepository;
import com.vengalarao.enterprise_order_platform.service.JwtService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    // OncePerRequestFilter makes sure that the JWT logic runs once perHTTP Request.
    // The filter's job is to turn a valid JWT into Spring security's Authentication
    // object and place it in SecurityContextHolder. Spring security then treats the
    // request as authenticated.
    private final JwtService jwtService;
    private final UserRepository userRepository;

    public JwtAuthenticationFilter(
            JwtService jwtService,
            UserRepository userRepository) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        // 1. Read and Extract bearer token from the authorization header.
        String authHeader = request.getHeader("Authorization");
        // If there is no authorization header OR authorization header is not a bearer
        // token then this JWT filter does nothing and request goes through Spring
        // Security.
        System.out.println("Authorization header: " + authHeader);
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            // requests like /api/auth/register and /api/auth/login doesn't have JWT so,
            // these request must be passed further down the spring security flow hence we
            // are not returning 401 if auth header is not present
            filterChain.doFilter(request, response);
            return;
        }
        // token starts from index 7 since the starting with "Bearer " which is 7
        // characters.
        String token = authHeader.substring(7);
        System.out.println("Token found");
        // 2. Validate the token and extract email.
        // This method validates signature + expiration.
        if (!jwtService.isValidToken(token)) {
            filterChain.doFilter(request, response);
            return;
        }
        System.out.println("Token valid: " + jwtService.isValidToken(token));
        String email = jwtService.extractEmail(token);
        System.out.println("Email from token: " + email);
        // 3. Load the user using this email and create spring security authentication.
        // DB is the current source of truth, there might be cases where token is
        // unexpired but user could have been deactivated after token issued.
        User user = userRepository.findByEmailIgnoreCase(email).orElse(null);
        System.out.println("User role from DB: " + user.getRole());

        // only continue if user exists and active
        if (user != null && Boolean.TRUE.equals(user.getActive())) {
            // Create authentication (Spring Security)
            List<GrantedAuthority> authorities = List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
            UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                    user.getEmail(),
                    null,
                    authorities);
            SecurityContextHolder.getContext().setAuthentication(authentication);
            System.out.println(
                    "Authentication: "
                            + SecurityContextHolder.getContext().getAuthentication());
        }
        filterChain.doFilter(request, response);
    }
}
