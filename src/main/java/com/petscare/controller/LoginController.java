
package com.petscare.controller;

import com.petscare.entity.*;
import com.petscare.repository.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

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

    @Value("${google.client-id:}")
    private String googleClientId;

    private final RestTemplate restTemplate = new RestTemplate();

    private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();
    private final SecurityContextHolderStrategy securityContextHolderStrategy = SecurityContextHolder
            .getContextHolderStrategy();

    private void saveAuthSession(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
        SecurityContext context = securityContextHolderStrategy.createEmptyContext();
        context.setAuthentication(authentication);
        securityContextHolderStrategy.setContext(context);
        securityContextRepository.saveContext(context, request, response);
    }

    private boolean usernameExists(String username) {
        return adminRepo.findByUsername(username).isPresent()
                || employeeRepo.findByUsername(username).isPresent()
                || rescueRepo.findByUsername(username).isPresent()
                || customerRepo.findByUsername(username).isPresent();
    }

    private Map<String, Object> buildAuthResponse(String username, String type, Integer userId, String redirect, String specialty) {
        HashMap<String, Object> responseMap = new HashMap<>();
        responseMap.put("success", true);
        responseMap.put("username", username);
        responseMap.put("redirect", redirect);
        responseMap.put("userId", userId);
        responseMap.put("type", type);
        if (specialty != null) {
            responseMap.put("specialty", specialty);
        }
        return responseMap;
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> payload, HttpServletRequest request,
            HttpServletResponse response) {
        String username = payload.get("username");
        String password = payload.get("password");
        String type = payload.get("type"); // customer, doctor, rescue, employee, admin, auto

        try {
            if (username != null && username.contains("@")
                    && (type == null || type.isBlank() || "customer".equalsIgnoreCase(type) || "auto".equalsIgnoreCase(type))) {
                Optional<Customer> byEmail = customerRepo.findByEmail(username.trim());
                if (byEmail.isPresent()) {
                    username = byEmail.get().getUsername();
                }
            }

            // 1. Perform Authentication
            UsernamePasswordAuthenticationToken token = new UsernamePasswordAuthenticationToken(username, password);
            Authentication authentication = authenticationManager.authenticate(token);

            // 2. Verify role matches selected tab (unless 'auto') before persisting session
            String resolvedRole = authentication.getAuthorities().isEmpty() ? ""
                    : authentication.getAuthorities().iterator().next().getAuthority();
            String expectedType = switch (resolvedRole) {
                case "ROLE_ADMIN" -> "admin";
                case "ROLE_RESCUE" -> "rescue";
                case "ROLE_CUSTOMER" -> "customer";
                default -> "doctor";
            };
            if (type != null && !type.isBlank() && !"auto".equalsIgnoreCase(type) && !"employee".equalsIgnoreCase(type)) {
                if (!expectedType.equalsIgnoreCase(type.trim())) {
                    String roleLabel = switch (expectedType) {
                        case "admin" -> "Admin";
                        case "rescue" -> "Rescue";
                        case "doctor" -> "Doctor";
                        default -> "Customer";
                    };
                    return ResponseEntity.ok(Map.of(
                            "success", false,
                            "message", "This account belongs to " + roleLabel + ". Please select the " + roleLabel + " tab."));
                }
            }
            type = expectedType;

            // 3. Persist Security Context now that role check succeeded
            saveAuthSession(authentication, request, response);

            String redirect = "/index.html";
            Integer userId = 0;
            String specialty = null;

            if ("ROLE_ADMIN".equals(resolvedRole)) {
                Optional<Admin> admin = adminRepo.findByUsername(username);
                if (admin.isPresent()) {
                    redirect = "/admin.html";
                    userId = admin.get().getId();
                }
            } else if ("ROLE_CUSTOMER".equals(resolvedRole)) {
                Optional<Customer> customer = customerRepo.findByUsername(username);
                if (customer.isPresent()) {
                    redirect = "/index.html";
                    userId = customer.get().getId();
                }
            } else if ("ROLE_RESCUE".equals(resolvedRole)) {
                Optional<RescueTeam> rescue = rescueRepo.findByUsername(username);
                if (rescue.isPresent()) {
                    redirect = "/rescue.html";
                    userId = rescue.get().getId();
                }
            } else {
                Optional<Employee> employee = employeeRepo.findByUsername(username);
                if (employee.isPresent()) {
                    String role = employee.get().getRole();
                    userId = employee.get().getId();
                    if ("Doctor".equalsIgnoreCase(role)) {
                        redirect = "/doctor.html";
                        specialty = employee.get().getSpecialty();
                    } else {
                        redirect = "/employee.html";
                    }
                }
            }

            return ResponseEntity.ok(buildAuthResponse(username, type, userId, redirect, specialty));

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.ok(Map.of(
                    "success", false,
                    "message", "Invalid username or password"));
        }
    }

    @PostMapping("/api/auth/register")
    public ResponseEntity<?> registerCustomer(@RequestBody Map<String, String> payload,
            HttpServletRequest request, HttpServletResponse response) {
        try {
            String firstName = payload.getOrDefault("firstName", "").trim();
            String lastName = payload.getOrDefault("lastName", "").trim();
            String username = payload.getOrDefault("username", "").trim();
            String password = payload.getOrDefault("password", "");
            String email = payload.getOrDefault("email", "").trim();
            String phone = payload.getOrDefault("phone", "").trim();
            String gender = payload.getOrDefault("gender", "Other").trim();

            if (firstName.isEmpty() || username.isEmpty() || password.length() < 4) {
                return ResponseEntity.ok(Map.of("success", false,
                        "message", "First name, username, and password (at least 4 characters) are required."));
            }
            if (usernameExists(username)) {
                return ResponseEntity.ok(Map.of("success", false,
                        "message", "Username already taken. Please choose another."));
            }
            if (!email.isEmpty() && customerRepo.findByEmail(email).isPresent()) {
                return ResponseEntity.ok(Map.of("success", false,
                        "message", "An account with this email already exists. Please log in."));
            }

            Customer customer = new Customer();
            customer.setFirstName(firstName);
            customer.setLastName(lastName.isEmpty() ? "." : lastName);
            customer.setUsername(username);
            customer.setPassword(password);
            customer.setEmail(email.isEmpty() ? null : email);
            customer.setPhone(phone);
            customer.setGender(gender);
            Customer saved = customerRepo.save(customer);

            Authentication auth = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(saved.getUsername(), password));
            saveAuthSession(auth, request, response);

            return ResponseEntity.ok(buildAuthResponse(saved.getUsername(), "customer", saved.getId(), "/index.html", null));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.ok(Map.of("success", false, "message", "Registration failed: " + e.getMessage()));
        }
    }

    @GetMapping("/api/auth/google-config")
    public ResponseEntity<?> googleConfig() {
        boolean enabled = googleClientId != null && !googleClientId.isBlank();
        return ResponseEntity.ok(Map.of("enabled", enabled, "clientId", enabled ? googleClientId.trim() : ""));
    }

    @PostMapping("/api/auth/google")
    public ResponseEntity<?> googleSignIn(@RequestBody Map<String, String> payload,
            HttpServletRequest request, HttpServletResponse response) {
        if (googleClientId == null || googleClientId.isBlank()) {
            return ResponseEntity.ok(Map.of("success", false,
                    "message", "Google Sign-In is not configured on the server yet (missing GOOGLE_CLIENT_ID)."));
        }
        String credential = payload.get("credential");
        if (credential == null || credential.isBlank()) {
            return ResponseEntity.ok(Map.of("success", false, "message", "Missing Google credential token."));
        }

        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> tokenInfo = restTemplate.getForObject(
                    "https://oauth2.googleapis.com/tokeninfo?id_token={idToken}",
                    Map.class,
                    credential);

            if (tokenInfo == null || !googleClientId.trim().equals(tokenInfo.get("aud"))) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Invalid Google token audience."));
            }
            if (!"true".equalsIgnoreCase(String.valueOf(tokenInfo.get("email_verified")))) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Google email is not verified."));
            }

            String email = String.valueOf(tokenInfo.get("email"));
            String givenName = tokenInfo.get("given_name") != null ? String.valueOf(tokenInfo.get("given_name")) : "Pet";
            String familyName = tokenInfo.get("family_name") != null ? String.valueOf(tokenInfo.get("family_name")) : "Lover";

            Customer customer = customerRepo.findByEmail(email).orElseGet(() -> {
                Customer created = new Customer();
                created.setFirstName(givenName);
                created.setLastName(familyName);
                created.setEmail(email);
                String base = email.split("@")[0].replaceAll("[^a-zA-Z0-9_]", "");
                if (base.isEmpty()) base = "google_user";
                String candidate = base;
                int suffix = 1;
                while (usernameExists(candidate)) {
                    candidate = base + suffix++;
                }
                created.setUsername(candidate);
                created.setPassword("GOOGLE_AUTH_" + UUID.randomUUID());
                return customerRepo.save(created);
            });

            Authentication auth = new UsernamePasswordAuthenticationToken(
                    customer.getUsername(),
                    null,
                    List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")));
            saveAuthSession(auth, request, response);

            return ResponseEntity.ok(buildAuthResponse(customer.getUsername(), "customer", customer.getId(), "/index.html", null));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.ok(Map.of("success", false, "message", "Google Sign-In failed: " + e.getMessage()));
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

        HashMap<String, Object> res = new HashMap<>();
        res.put("authenticated", true);
        res.put("username", username);
        res.put("role", role);

        if ("ROLE_DOCTOR".equals(role)) {
            employeeRepo.findByUsername(username).ifPresent(emp -> {
                res.put("userId", emp.getId());
                res.put("specialty", emp.getSpecialty() != null ? emp.getSpecialty() : "General");
                res.put("name", emp.getFirstName() + " " + emp.getLastName());
                res.put("passwordChanged", Boolean.TRUE.equals(emp.getPasswordChanged()));
            });
        } else if ("ROLE_RESCUE".equals(role)) {
            rescueRepo.findByUsername(username).ifPresent(r -> {
                res.put("userId", r.getId());
                res.put("name", r.getFirstName() + " " + r.getLastName());
                res.put("passwordChanged", Boolean.TRUE.equals(r.getPasswordChanged()));
            });
        } else if ("ROLE_ADMIN".equals(role)) {
            adminRepo.findByUsername(username).ifPresent(a -> res.put("userId", a.getId()));
        } else if ("ROLE_CUSTOMER".equals(role)) {
            customerRepo.findByUsername(username).ifPresent(c -> {
                res.put("userId", c.getId());
                res.put("name", c.getFirstName() + " " + c.getLastName());
                res.put("phone", c.getPhone() != null ? c.getPhone() : "");
                res.put("needsPasswordSetup", c.getPassword() != null && c.getPassword().startsWith("GOOGLE_AUTH_"));
            });
        }
        return ResponseEntity.ok(res);
    }

    @PostMapping("/api/auth/change-password")
    public ResponseEntity<?> changePassword(@RequestBody Map<String, String> payload, Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getName())) {
            return ResponseEntity.ok(Map.of("success", false, "message", "Please log in first."));
        }

        String currentPassword = payload.getOrDefault("currentPassword", "");
        String newPassword = payload.getOrDefault("newPassword", "");
        String confirmPassword = payload.get("confirmPassword");

        if (newPassword.length() < 4) {
            return ResponseEntity.ok(Map.of("success", false, "message", "New password must be at least 4 characters."));
        }
        if (confirmPassword != null && !newPassword.equals(confirmPassword)) {
            return ResponseEntity.ok(Map.of("success", false, "message", "New password and confirmation do not match."));
        }

        String username = authentication.getName();
        String role = authentication.getAuthorities().isEmpty() ? ""
                : authentication.getAuthorities().iterator().next().getAuthority();

        if ("ROLE_ADMIN".equals(role)) {
            var opt = adminRepo.findByUsername(username);
            if (opt.isPresent()) {
                Admin a = opt.get();
                if (!a.getPassword().equals(currentPassword)) {
                    return ResponseEntity.ok(Map.of("success", false, "message", "Current password is incorrect."));
                }
                a.setPassword(newPassword);
                adminRepo.save(a);
                return ResponseEntity.ok(Map.of("success", true, "message", "Admin password updated successfully."));
            }
        } else if ("ROLE_DOCTOR".equals(role)) {
            var opt = employeeRepo.findByUsername(username);
            if (opt.isPresent()) {
                Employee emp = opt.get();
                if (Boolean.TRUE.equals(emp.getPasswordChanged())) {
                    return ResponseEntity.ok(Map.of(
                            "success", false,
                            "passwordChanged", true,
                            "message", "Password has already been changed once and cannot be changed again."));
                }
                if (!emp.getPassword().equals(currentPassword)) {
                    return ResponseEntity.ok(Map.of("success", false, "message", "Current password is incorrect."));
                }
                emp.setPassword(newPassword);
                emp.setPasswordChanged(true);
                employeeRepo.save(emp);
                return ResponseEntity.ok(Map.of(
                        "success", true,
                        "passwordChanged", true,
                        "message", "Password updated! One-time password change is now complete."));
            }
        } else if ("ROLE_RESCUE".equals(role)) {
            var opt = rescueRepo.findByUsername(username);
            if (opt.isPresent()) {
                RescueTeam r = opt.get();
                if (Boolean.TRUE.equals(r.getPasswordChanged())) {
                    return ResponseEntity.ok(Map.of(
                            "success", false,
                            "passwordChanged", true,
                            "message", "Password has already been changed once and cannot be changed again."));
                }
                if (!r.getPassword().equals(currentPassword)) {
                    return ResponseEntity.ok(Map.of("success", false, "message", "Current password is incorrect."));
                }
                r.setPassword(newPassword);
                r.setPasswordChanged(true);
                rescueRepo.save(r);
                return ResponseEntity.ok(Map.of(
                        "success", true,
                        "passwordChanged", true,
                        "message", "Password updated! One-time password change is now complete."));
            }
        } else if ("ROLE_CUSTOMER".equals(role)) {
            var opt = customerRepo.findByUsername(username);
            if (opt.isPresent()) {
                Customer c = opt.get();
                boolean googleOnly = c.getPassword() != null && c.getPassword().startsWith("GOOGLE_AUTH_");
                if (!googleOnly && !c.getPassword().equals(currentPassword)) {
                    return ResponseEntity.ok(Map.of("success", false, "message", "Current password is incorrect."));
                }
                c.setPassword(newPassword);
                customerRepo.save(c);
                return ResponseEntity.ok(Map.of("success", true, "message", "Password updated successfully."));
            }
        }

        return ResponseEntity.ok(Map.of("success", false, "message", "Account not found."));
    }
}
