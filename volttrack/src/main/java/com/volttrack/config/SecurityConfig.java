package com.volttrack.config;

import com.volttrack.repository.UserRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Session-cookie authentication (form login posted via fetch), BCrypt hashing and role rules:
 * ADMIN = everything; OPERATOR = view all, run sessions, register vehicles, handle payments.
 * CSRF is disabled for this demo (same-origin SPA); enable it before any production use.
 */
@Configuration @EnableWebSecurity
public class SecurityConfig {

    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean UserDetailsService userDetailsService(UserRepository repo) {
        return username -> repo.findByUsername(username)
                .map(u -> org.springframework.security.core.userdetails.User.withUsername(u.getUsername())
                        .password(u.getPasswordHash()).roles(u.getRole().name()).build())
                .orElseThrow(() -> new UsernameNotFoundException(username));
    }

    @Bean SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.csrf(c -> c.disable())
            .authorizeHttpRequests(a -> a
                .requestMatchers("/login.html", "/css/**", "/js/**", "/images/**", "/favicon.ico", "/error").permitAll()
                .requestMatchers("/api/auth/login").permitAll()
                .requestMatchers("/api/reports/**", "/api/network/reconcile").hasRole("ADMIN")
                .requestMatchers(HttpMethod.PUT, "/api/tariffs/**", "/api/stations/**", "/api/vehicles/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/stations/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.DELETE, "/api/stations/**", "/api/vehicles/**").hasRole("ADMIN")
                .anyRequest().authenticated())
            .formLogin(f -> f.loginPage("/login.html").loginProcessingUrl("/api/auth/login")
                .successHandler((req, res, auth) -> json(res, 200, "{\"ok\":true}"))
                .failureHandler((req, res, ex) -> json(res, 401, "{\"message\":\"Invalid username or password\"}")))
            .logout(l -> l.logoutUrl("/api/auth/logout").logoutSuccessHandler((req, res, auth) -> res.setStatus(200)))
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) -> {
                    if (req.getRequestURI().startsWith("/api/")) json(res, 401, "{\"message\":\"Not authenticated\"}");
                    else res.sendRedirect("/login.html");
                })
                .accessDeniedHandler((req, res, ex) -> json(res, 403, "{\"message\":\"You do not have permission for this action\"}")));
        return http.build();
    }

    private static void json(jakarta.servlet.http.HttpServletResponse res, int status, String body) throws java.io.IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        res.getWriter().write(body);
    }
}
