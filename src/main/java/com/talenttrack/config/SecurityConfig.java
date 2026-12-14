package com.talenttrack.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.io.IOException;

/**
 * Role-based access with HTTP Basic auth.
 *
 * <ul>
 *   <li><b>VIEWER</b> can read and search candidates.</li>
 *   <li><b>RECRUITER</b> can also create, update and delete them.</li>
 * </ul>
 *
 * Basic auth with in-memory users keeps the assignment self-contained; in production this would be replaced
 * by an identity provider (OAuth2 / OIDC JWTs), without touching the controllers. See docs/DESIGN.md.
 */
@Configuration
public class SecurityConfig {

    static final String VIEWER = "VIEWER";
    static final String RECRUITER = "RECRUITER";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // Stateless JSON API: no session cookie, so there is nothing for CSRF to abuse.
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/", "/index.html", "/app.js", "/app.css", "/favicon.ico", "/error").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/**").hasAnyRole(VIEWER, RECRUITER)
                        .requestMatchers("/api/**").hasRole(RECRUITER)
                        .anyRequest().denyAll())
                .httpBasic(basic -> basic.authenticationEntryPoint(unauthorizedEntryPoint()))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(unauthorizedEntryPoint())
                        .accessDeniedHandler(accessDeniedHandler()))
                .headers(Customizer.withDefaults());
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        // bcrypt by default, and still able to verify hashes from other algorithms if we migrate later.
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    UserDetailsService users(PasswordEncoder encoder,
                             @Value("${app.security.recruiter-password}") String recruiterPassword,
                             @Value("${app.security.viewer-password}") String viewerPassword) {
        return new InMemoryUserDetailsManager(
                User.withUsername("recruiter").password(encoder.encode(recruiterPassword)).roles(RECRUITER).build(),
                User.withUsername("viewer").password(encoder.encode(viewerPassword)).roles(VIEWER).build());
    }

    /**
     * 401 as problem JSON. The {@code WWW-Authenticate} challenge is left out for requests from our own web page
     * (marked with {@code X-Requested-With}), so the browser does not pop up its own login dialog.
     */
    private static AuthenticationEntryPoint unauthorizedEntryPoint() {
        return (request, response, ex) -> {
            if (!"XMLHttpRequest".equals(request.getHeader("X-Requested-With"))) {
                response.setHeader("WWW-Authenticate", "Basic realm=\"TalentTrack\"");
            }
            writeProblem(request, response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized",
                    "Valid credentials are required");
        };
    }

    private static AccessDeniedHandler accessDeniedHandler() {
        return (request, response, ex) -> writeProblem(request, response, HttpServletResponse.SC_FORBIDDEN,
                "Forbidden", "You do not have permission to perform this action");
    }

    private static void writeProblem(HttpServletRequest request, HttpServletResponse response, int status,
                                     String title, String detail) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        // Only constant strings and the request path go into this JSON; the path is escaped below.
        String instance = request.getRequestURI().replace("\\", "\\\\").replace("\"", "\\\"");
        response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"" + title + "\",\"status\":" + status
                + ",\"detail\":\"" + detail + "\",\"instance\":\"" + instance + "\"}");
    }
}
