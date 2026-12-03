package com.petscare.security;

import com.petscare.service.CustomUserDetailsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Autowired
    private AuthSuccessHandler authSuccessHandler;
    @Autowired
    private AuthFailureHandler authFailureHandler;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        // Auth pages, PWA assets, and gateway callbacks must remain reachable before sign-in
                        .requestMatchers(
                                "/login.html", "/register.html", "/thank_you.html",
                                "/manifest.json", "/sw.js", "/icons/**", "/.well-known/**", "/favicon.ico",
                                "/style.css", "/css/**", "/js/**", "/images/**")
                        .permitAll()
                        .requestMatchers(
                                "/login", "/form-login", "/logout",
                                "/api/auth/register", "/api/auth/google-config",
                                "/api/auth/google", "/api/auth/me",
                                "/api/payment/success", "/api/payment/fail", "/api/payment/cancel",
                                "/api/donation/success")
                        .permitAll()

                        // Signed-in staff/customers may read doctor/rescue directories on About Us
                        .requestMatchers(HttpMethod.GET, "/api/admin/doctor", "/api/admin/rescue_list")
                        .authenticated()

                        // Admin portal & payment configuration
                        .requestMatchers("/admin.html", "/api/admin/**", "/api/payment/settings")
                        .hasRole("ADMIN")

                        // Doctor & treatment portal
                        .requestMatchers("/doctor.html", "/api/doctor/**", "/api/treatment/**")
                        .hasAnyRole("DOCTOR", "ADMIN")

                        // Rescue portal
                        .requestMatchers("/rescue.html", "/api/rescue/**")
                        .hasAnyRole("RESCUE", "ADMIN")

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
                        .deleteCookies("JSESSIONID")
                        .permitAll());
        return http.build();
    }

    @Bean
    public AuthenticationManager authenticationManager(CustomUserDetailsService userDetailsService) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(userDetailsService);
        return new ProviderManager(provider);
    }
}
