
package com.petscare.controller;

import com.petscare.entity.*;
import com.petscare.repository.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

@RestController
public class LoginController {

    @Autowired
    private AuthenticationManager authenticationManager;

    @Autowired
    private AdminRepository adminRepo;
    @Autowired
    private CustomerRepository customerRepo;
    @Autowired
    private EmployeeRepository employeeRepo;
    @Autowired
    private RescueTeamRepository rescueRepo;

    private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();
    private final SecurityContextHolderStrategy securityContextHolderStrategy = SecurityContextHolder
            .getContextHolderStrategy();

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> payload, HttpServletRequest request,
            HttpServletResponse response) {
        String username = payload.get("username");
        String password = payload.get("password");
        String type = payload.get("type"); // customer, doctor, rescue, employee, admin

        try {
            // 1. Perform Authentication
            UsernamePasswordAuthenticationToken token = new UsernamePasswordAuthenticationToken(username, password);
            Authentication authentication = authenticationManager.authenticate(token);

            // 2. Set Security Context
            SecurityContext context = securityContextHolderStrategy.createEmptyContext();
            context.setAuthentication(authentication);
            securityContextHolderStrategy.setContext(context);
            securityContextRepository.saveContext(context, request, response);

            // 3. Determine Redirect & User ID based on Role/Type
            String resolvedRole = authentication.getAuthorities().isEmpty() ? ""
                    : authentication.getAuthorities().iterator().next().getAuthority();
            if (type == null || type.isBlank() || "auto".equalsIgnoreCase(type)) {
                if ("ROLE_ADMIN".equals(resolvedRole)) type = "admin";
                else if ("ROLE_RESCUE".equals(resolvedRole)) type = "rescue";
                else if ("ROLE_CUSTOMER".equals(resolvedRole)) type = "customer";
                else type = "doctor";
            }

            String redirect = "/index.html";
            Integer userId = 0;
            String specialty = null;

            // Fetch user details to get ID and specific redirect
            if ("admin".equalsIgnoreCase(type)) {
                Optional<Admin> admin = adminRepo.findByUsername(username);
                if (admin.isPresent()) {
                    redirect = "/admin.html";
                    userId = admin.get().getId();
                }
            } else if ("customer".equalsIgnoreCase(type)) {
                Optional<Customer> customer = customerRepo.findByUsername(username);
                if (customer.isPresent()) {
                    redirect = "/client.html";
                    userId = customer.get().getId();
                }
            } else if ("rescue".equalsIgnoreCase(type)) {
                Optional<RescueTeam> rescue = rescueRepo.findByUsername(username);
                if (rescue.isPresent()) {
                    redirect = "/rescue.html";
                    userId = rescue.get().getId();
                }
            } else {
                // Employee / Doctor
                Optional<Employee> employee = employeeRepo.findByUsername(username);
                if (employee.isPresent()) {
                    String role = employee.get().getRole();
                    userId = employee.get().getId();

                    if ("Doctor".equalsIgnoreCase(role)) {
                        redirect = "/doctor.html";
                        specialty = employee.get().getSpecialty(); // Get doctor's specialty
                    } else {
                        redirect = "/employee.html";
                    }
                }
            }

            // Build response map
            java.util.HashMap<String, Object> responseMap = new java.util.HashMap<>();
            responseMap.put("success", true);
            responseMap.put("redirect", redirect);
            responseMap.put("userId", userId);
            responseMap.put("type", type);
            if (specialty != null) {
                responseMap.put("specialty", specialty);
            }

            return ResponseEntity.ok(responseMap);

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.ok(Map.of(
                    "success", false,
                    "message", "Invalid username or password"));
        }
    }

    @GetMapping("/api/auth/me")
    public ResponseEntity<?> currentUser(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getName())) {
            return ResponseEntity.ok(Map.of("authenticated", false));
        }
        String username = authentication.getName();
        String role = authentication.getAuthorities().isEmpty() ? ""
                : authentication.getAuthorities().iterator().next().getAuthority();

        java.util.HashMap<String, Object> res = new java.util.HashMap<>();
        res.put("authenticated", true);
        res.put("username", username);
        res.put("role", role);

        if ("ROLE_DOCTOR".equals(role)) {
            employeeRepo.findByUsername(username).ifPresent(emp -> {
                res.put("userId", emp.getId());
                res.put("specialty", emp.getSpecialty() != null ? emp.getSpecialty() : "General");
                res.put("name", emp.getFirstName() + " " + emp.getLastName());
            });
        } else if ("ROLE_RESCUE".equals(role)) {
            rescueRepo.findByUsername(username).ifPresent(r -> {
                res.put("userId", r.getId());
                res.put("name", r.getFirstName() + " " + r.getLastName());
            });
        } else if ("ROLE_ADMIN".equals(role)) {
            adminRepo.findByUsername(username).ifPresent(a -> res.put("userId", a.getId()));
        } else if ("ROLE_CUSTOMER".equals(role)) {
            customerRepo.findByUsername(username).ifPresent(c -> res.put("userId", c.getId()));
        }
        return ResponseEntity.ok(res);
    }
}
