package com.petscare.security;

import com.petscare.service.CustomUserDetailsService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.function.Supplier;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Autowired
    private AuthSuccessHandler authSuccessHandler;
    @Autowired
    private AuthFailureHandler authFailureHandler;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        CookieCsrfTokenRepository csrfTokenRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfTokenRepository.setCookieCustomizer(cookie -> cookie.sameSite("Lax").path("/"));

        http
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler())
                        .ignoringRequestMatchers(
                                "/api/payment/success",
                                "/api/payment/fail",
                                "/api/payment/cancel",
                                "/api/donation/success"))
                .addFilterAfter(new CsrfCookieFilter(), BasicAuthenticationFilter.class)
                .headers(headers -> {
                    headers.contentTypeOptions(Customizer.withDefaults());
                    headers.frameOptions(frame -> frame.deny());
                    headers.referrerPolicy(rp -> rp.policy(
                            ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN));
                    headers.permissionsPolicy(pp -> pp.policy("geolocation=(), microphone=(), camera=(self)"));
                    headers.contentSecurityPolicy(csp -> csp.policyDirectives(
                            "default-src 'self'; "
                                    + "script-src 'self' 'unsafe-inline' https://accounts.google.com; "
                                    + "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com https://cdnjs.cloudflare.com; "
                                    + "font-src 'self' https://fonts.gstatic.com https://cdnjs.cloudflare.com data:; "
                                    + "img-src 'self' data: https: blob:; "
                                    + "connect-src 'self' https://accounts.google.com https://oauth2.googleapis.com; "
                                    + "frame-src https://accounts.google.com; "
                                    + "form-action 'self' https://sandbox.sslcommerz.com https://securepay.sslcommerz.com; "
                                    + "base-uri 'self'; "
                                    + "object-src 'none'; "
                                    + "frame-ancestors 'none'"));
                })
                .sessionManagement(session -> {
                    session.sessionFixation(sf -> sf.changeSessionId());
                    session.maximumSessions(5);
                })
                .authorizeHttpRequests(auth -> auth
                        // Auth pages, PWA assets, and gateway callbacks must remain reachable before sign-in
                        .requestMatchers(
                                "/login.html", "/register.html", "/thank_you.html",
                                "/manifest.json", "/sw.js", "/icons/**", "/.well-known/**", "/favicon.ico",
                                "/style.css", "/css/**", "/js/**", "/images/**")
                        .permitAll()
                        .requestMatchers(
                                "/login", "/form-login",
                                "/api/auth/register", "/api/auth/google-config",
                                "/api/auth/google", "/api/auth/me", "/api/auth/csrf",
                                "/api/payment/success", "/api/payment/fail", "/api/payment/cancel",
                                "/api/donation/success")
                        .permitAll()

                        // Signed-in staff/customers may read doctor/rescue directories on About Us
                        .requestMatchers(HttpMethod.GET, "/api/admin/doctor", "/api/admin/rescue_list")
                        .authenticated()

                        // Admin portal, payment config, donor PII list, and debug endpoints
                        .requestMatchers(
                                "/admin.html", "/api/admin/**", "/api/payment/settings",
                                "/api/payment/test/**", "/api/donation/list")
                        .hasRole("ADMIN")

                        // Doctor & treatment portal
                        .requestMatchers("/doctor.html", "/api/doctor/**", "/api/treatment/**")
                        .hasAnyRole("DOCTOR", "ADMIN")

                        // Rescue portal
                        .requestMatchers("/rescue.html", "/api/rescue/**")
                        .hasAnyRole("RESCUE", "ADMIN")

                        // Employee order portal
                        .requestMatchers("/employee.html", "/api/employee/**")
                        .hasAnyRole("EMPLOYEE", "ADMIN")

                        // Customer dashboard
                        .requestMatchers("/client.html", "/api/customer/**", "/api/client/**")
                        .hasAnyRole("CUSTOMER", "ADMIN")

                        // All main application pages & emergency/shop/adoption/track actions require sign-in first
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage("/login.html")
                        .loginProcessingUrl("/form-login")
                        .successHandler(authSuccessHandler)
                        .failureHandler(authFailureHandler)
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login.html")
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies("JSESSIONID", "XSRF-TOKEN", "user", "type", "role",
                                "specialty", "doctorId", "rescueId", "customerId", "userId")
                        .permitAll());
        return http.build();
    }

    @Bean
    public AuthenticationManager authenticationManager(
            CustomUserDetailsService userDetailsService,
            PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }

    /**
     * Resolves plain header tokens from XSRF-TOKEN cookies in SPA fetch requests,
     * while preserving XOR BREACH protection for form parameters.
     */
    static final class SpaCsrfTokenRequestHandler extends CsrfTokenRequestAttributeHandler {
        private final CsrfTokenRequestHandler delegate = new XorCsrfTokenRequestAttributeHandler();

        @Override
        public void handle(HttpServletRequest request, HttpServletResponse response, Supplier<CsrfToken> csrfToken) {
            this.delegate.handle(request, response, csrfToken);
        }

        @Override
        public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken csrfToken) {
            String headerValue = request.getHeader(csrfToken.getHeaderName());
            return StringUtils.hasText(headerValue)
                    ? super.resolveCsrfTokenValue(request, csrfToken)
                    : this.delegate.resolveCsrfTokenValue(request, csrfToken);
        }
    }

    /**
     * Ensures the deferred CSRF token is loaded so the XSRF-TOKEN cookie is issued on initial GET requests.
     */
    static final class CsrfCookieFilter extends OncePerRequestFilter {
        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
                throws ServletException, IOException {
            CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
            if (csrfToken != null) {
                csrfToken.getToken();
            }
            filterChain.doFilter(request, response);
        }
    }
}
