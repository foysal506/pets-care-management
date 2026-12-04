package com.petscare.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@Order(1)
public class RequestResponseLoggingFilter extends OncePerRequestFilter {

    private static final Logger logger = LoggerFactory.getLogger(RequestResponseLoggingFilter.class);

    private static final Set<String> SENSITIVE_KEYS = Set.of(
            "password", "currentpassword", "newpassword", "confirmpassword",
            "credential", "storepassword", "api_key", "apikey", "val_id", "token", "_csrf");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) return true;
        return !(uri.startsWith("/api/") || "/login".equals(uri));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        long startTime = System.currentTimeMillis();
        logRequest(request);

        filterChain.doFilter(request, response);

        long duration = System.currentTimeMillis() - startTime;
        logResponse(response, duration);
    }

    private void logRequest(HttpServletRequest request) {
        String uri = request.getRequestURI();
        logger.info("REQUEST  | {} {} | Client={}", request.getMethod(), uri, request.getRemoteAddr());

        if (!request.getParameterMap().isEmpty()) {
            String params = request.getParameterMap().entrySet().stream()
                    .map(entry -> {
                        String key = entry.getKey();
                        if (key != null && SENSITIVE_KEYS.contains(key.toLowerCase())) {
                            return key + "=***";
                        }
                        return key + "=" + String.join(",", entry.getValue());
                    })
                    .collect(Collectors.joining(", "));
            logger.info("Params   | {}", params);
        }
    }

    private void logResponse(HttpServletResponse response, long duration) {
        int status = response.getStatus();
        logger.info("RESPONSE | Status={} | Duration={}ms", status, duration);
    }
}
