package com.petscare.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.petscare.entity.Employee;
import com.petscare.repository.EmployeeRepository;
import com.petscare.repository.RescueTeamRepository;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

@Component
public class AuthSuccessHandler implements AuthenticationSuccessHandler {

    @Autowired
    private EmployeeRepository employeeRepository;
    @Autowired
    private RescueTeamRepository rescueRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private void addSecureCookie(HttpServletRequest request, HttpServletResponse response, String name, String value) {
        if (value == null) {
            return;
        }
        ResponseCookie cookie = ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(request.isSecure())
                .sameSite("Lax")
                .path("/")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
            Authentication authentication) throws IOException, ServletException {
        String username = authentication.getName();
        Collection<? extends GrantedAuthority> authorities = authentication.getAuthorities();
        String role = authorities.isEmpty() ? "" : authorities.iterator().next().getAuthority();
        String redirectUrl = "/index.html";

        addSecureCookie(request, response, "user", username);

        if ("ROLE_ADMIN".equals(role)) {
            redirectUrl = "/admin.html";
            addSecureCookie(request, response, "type", "admin");
        } else if ("ROLE_DOCTOR".equals(role)) {
            redirectUrl = "/doctor.html";
            addSecureCookie(request, response, "type", "doctor");
            Optional<Employee> doc = employeeRepository.findByUsername(username);
            if (doc.isPresent()) {
                addSecureCookie(request, response, "role", doc.get().getRole());
                addSecureCookie(request, response, "specialty", doc.get().getSpecialty());
                addSecureCookie(request, response, "doctorId", String.valueOf(doc.get().getId()));
            }
        } else if ("ROLE_EMPLOYEE".equals(role)) {
            redirectUrl = "/employee.html";
            addSecureCookie(request, response, "type", "employee");
        } else if ("ROLE_RESCUE".equals(role)) {
            redirectUrl = "/rescue.html";
            addSecureCookie(request, response, "type", "rescue");
            rescueRepository.findByUsername(username).ifPresent(r ->
                    addSecureCookie(request, response, "rescueId", String.valueOf(r.getId())));
        } else {
            redirectUrl = "/index.html";
            addSecureCookie(request, response, "type", "customer");
        }

        response.setContentType("application/json");
        response.getWriter().write(objectMapper.writeValueAsString(Map.of(
                "success", true,
                "redirect", redirectUrl)));
    }
}
