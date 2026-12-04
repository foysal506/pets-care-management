package com.petscare.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory per-IP sliding-window rate limiter for authentication and sensitive public submission endpoints.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter extends OncePerRequestFilter {

    private static final int MAX_TRACKED_KEYS = 10_000;

    private record Rule(String bucket, int maxRequests, long windowMs, String message) {
    }

    private final Map<String, Deque<Long>> requestWindows = new ConcurrentHashMap<>();

    private Rule resolveRule(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return null;
        }
        String uri = request.getRequestURI();
        if (uri == null) {
            return null;
        }
        if ("/login".equals(uri) || "/form-login".equals(uri) || "/api/auth/google".equals(uri)) {
            return new Rule("auth", 20, 60_000L, "Too many login attempts. Please wait a minute and try again.");
        }
        if ("/api/auth/register".equals(uri)) {
            return new Rule("register", 10, 300_000L, "Too many registration attempts. Please try again later.");
        }
        if ("/api/auth/change-password".equals(uri)) {
            return new Rule("pwchange", 10, 300_000L, "Too many password change attempts. Please try again later.");
        }
        if ("/api/emergency/submit".equals(uri)
                || "/api/donation/init".equals(uri)
                || "/api/adoption/request".equals(uri)
                || "/api/track".equals(uri)) {
            return new Rule("public_post", 40, 60_000L, "Too many requests. Please slow down and try again.");
        }
        return null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        Rule rule = resolveRule(request);
        if (rule == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String clientIp = request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
        String key = rule.bucket() + ":" + clientIp;
        long now = System.currentTimeMillis();

        if (requestWindows.size() > MAX_TRACKED_KEYS) {
            requestWindows.clear();
        }

        Deque<Long> timestamps = requestWindows.computeIfAbsent(key, k -> new ArrayDeque<>());
        boolean allowed;
        synchronized (timestamps) {
            long cutoff = now - rule.windowMs();
            while (!timestamps.isEmpty() && timestamps.peekFirst() < cutoff) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= rule.maxRequests()) {
                allowed = false;
            } else {
                timestamps.addLast(now);
                allowed = true;
            }
        }

        if (!allowed) {
            response.setStatus(429);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"success\":false,\"message\":\"" + rule.message() + "\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }
}
