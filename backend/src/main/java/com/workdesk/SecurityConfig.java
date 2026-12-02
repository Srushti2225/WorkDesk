package com.workdesk;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.cors.*;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Component
class JwtService {
    private final SecretKey key;

    JwtService(@Value("${app.jwt-secret:}") String configured) {
        String secret = configured;
        if (secret.isBlank()) {
            throw new IllegalStateException(
                "Set JWT_SECRET before starting WorkDesk. Use a random secret with at least 32 characters."
            );
        }
        if (secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET must contain at least 32 characters");
        }
        key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    String issue(User user) {
        return Jwts.builder()
            .subject(user.email)
            .claim("role", user.role.name())
            .issuedAt(new Date())
            .expiration(new Date(System.currentTimeMillis() + 86400000))
            .signWith(key)
            .compact();
    }

    Claims parse(String token) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }
}

@Component
class JwtFilter extends OncePerRequestFilter {
    private final JwtService jwt;
    private final UserRepository users;

    JwtFilter(JwtService jwt, UserRepository users) {
        this.jwt = jwt;
        this.users = users;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
        throws ServletException, java.io.IOException {
        String h = req.getHeader("Authorization");
        if (h != null && h.startsWith("Bearer ")) {
            try {
                var c = jwt.parse(h.substring(7));
                var u = users.findByEmailIgnoreCase(c.getSubject()).orElse(null);
                if (u != null && u.active && u.organization != null && u.organization.active) {
                    SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                            u.email,
                            null,
                            List.of(new SimpleGrantedAuthority("ROLE_" + u.role))
                        )
                    );
                }
            } catch (JwtException | IllegalArgumentException ignored) {
            }
        }
        chain.doFilter(req, res);
    }
}

@Configuration
@EnableMethodSecurity
class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecurityFilterChain filterChain(
        HttpSecurity http,
        JwtFilter jwt,
        @Value("${app.cors-origin:http://localhost:5173}") String origin
    ) throws Exception {
        http
            .csrf(c -> c.disable())
            .cors(c -> c.configurationSource(r -> {
                var x = new CorsConfiguration();
                x.setAllowedOrigins(List.of(origin));
                x.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
                x.setAllowedHeaders(List.of("Authorization", "Content-Type"));
                return x;
            }))
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(e -> e
                .authenticationEntryPoint((q, r, x) -> r.sendError(401, "Unauthorized"))
                .accessDeniedHandler((q, r, x) -> r.sendError(403, "Forbidden"))
            )
            .authorizeHttpRequests(a -> a
                .requestMatchers(
                    "/api/auth/**",
                    "/actuator/health",
                    "/v3/api-docs/**",
                    "/swagger-ui/**",
                    "/swagger-ui.html"
                ).permitAll()
                .anyRequest().authenticated()
            )
            .addFilterBefore(jwt, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    OpenAPI workDeskOpenApi() {
        return new OpenAPI()
            .info(new Info()
                .title("WorkDesk Multi-Tenant API")
                .version("1.0.0")
                .description("Multi-organization IT help desk API with JWT authentication and strict tenant isolation."))
            .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
            .components(new Components().addSecuritySchemes(
                "bearerAuth",
                new SecurityScheme()
                    .type(SecurityScheme.Type.HTTP)
                    .scheme("bearer")
                    .bearerFormat("JWT")
            ));
    }
}

@RestControllerAdvice
class ApiErrors {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ApiErrors.class);

    @ExceptionHandler(ApiException.class)
    org.springframework.http.ResponseEntity<?> api(ApiException e) {
        return org.springframework.http.ResponseEntity.status(e.status).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
    org.springframework.http.ResponseEntity<?> validation(Exception e) {
        return org.springframework.http.ResponseEntity.badRequest().body(Map.of("error", "Please check the submitted fields."));
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    org.springframework.http.ResponseEntity<?> unreadable(Exception e) {
        return org.springframework.http.ResponseEntity.badRequest()
            .body(Map.of("error", "The request contains an invalid value. Please check the selected status or priority."));
    }

    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    org.springframework.http.ResponseEntity<?> duplicate(Exception e) {
        return org.springframework.http.ResponseEntity.badRequest()
            .body(Map.of("error", "The account or organization could not be created with those details."));
    }

    @ExceptionHandler(Exception.class)
    org.springframework.http.ResponseEntity<?> unexpected(Exception e) {
        log.error("Unhandled WorkDesk API error", e);
        return org.springframework.http.ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(Map.of("error", "The server could not complete this request. Check the backend console for details."));
    }
}
