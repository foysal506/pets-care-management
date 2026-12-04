package com.petscare.service;

import com.petscare.entity.Admin;
import com.petscare.entity.Customer;
import com.petscare.entity.Employee;
import com.petscare.entity.RescueTeam;
import com.petscare.repository.AdminRepository;
import com.petscare.repository.CustomerRepository;
import com.petscare.repository.EmployeeRepository;
import com.petscare.repository.RescueTeamRepository;
import com.petscare.security.InputValidator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    @Autowired
    private AdminRepository adminRepository;
    @Autowired
    private EmployeeRepository employeeRepository;
    @Autowired
    private CustomerRepository customerRepository;
    @Autowired
    private RescueTeamRepository rescueTeamRepository;

    private String resolveStoredHash(String storedPassword) {
        // Reject unhashed or Google-marker passwords from password-based login
        if (!InputValidator.isBcryptHash(storedPassword)) {
            return "$2a$10$invalidunusablepasswordhash000000000000000000000000000";
        }
        return storedPassword;
    }

    private String resolveEmployeeRole(String role) {
        if ("Doctor".equalsIgnoreCase(role)) {
            return "DOCTOR";
        }
        if ("Rescue".equalsIgnoreCase(role)) {
            return "RESCUE";
        }
        return "EMPLOYEE";
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Optional<Admin> admin = adminRepository.findByUsername(username);
        if (admin.isPresent()) {
            return User.builder()
                    .username(admin.get().getUsername())
                    .password(resolveStoredHash(admin.get().getPassword()))
                    .roles("ADMIN")
                    .build();
        }

        Optional<Employee> employee = employeeRepository.findByUsername(username);
        if (employee.isPresent()) {
            return User.builder()
                    .username(employee.get().getUsername())
                    .password(resolveStoredHash(employee.get().getPassword()))
                    .roles(resolveEmployeeRole(employee.get().getRole()))
                    .build();
        }

        Optional<RescueTeam> rescue = rescueTeamRepository.findByUsername(username);
        if (rescue.isPresent()) {
            return User.builder()
                    .username(rescue.get().getUsername())
                    .password(resolveStoredHash(rescue.get().getPassword()))
                    .roles("RESCUE")
                    .build();
        }

        Optional<Customer> customer = customerRepository.findByUsername(username);
        if (customer.isPresent()) {
            Customer c = customer.get();
            // Google-only accounts cannot log in with a password until they explicitly set one
            String passwordHash = Boolean.TRUE.equals(c.getNeedsPasswordSetup())
                    ? "$2a$10$invalidgoogleaccountpasswordhash00000000000000000000000"
                    : resolveStoredHash(c.getPassword());
            return User.builder()
                    .username(c.getUsername())
                    .password(passwordHash)
                    .roles("CUSTOMER")
                    .build();
        }

        throw new UsernameNotFoundException("User not found");
    }
}
