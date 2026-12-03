package com.petscare.security;

import com.petscare.entity.Employee;
import com.petscare.entity.RescueTeam;
import com.petscare.repository.EmployeeRepository;
import com.petscare.repository.RescueTeamRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
public class StaffPasswordAndRoleSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EmployeeRepository employeeRepo;

    @Autowired
    private RescueTeamRepository rescueRepo;

    @Test
    void authFirstGateAndPublicAssets() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login.html"));

        mockMvc.perform(get("/login.html")).andExpect(status().isOk());
        mockMvc.perform(get("/register.html")).andExpect(status().isOk());
        mockMvc.perform(get("/style.css")).andExpect(status().isOk());
    }

    @Test
    void customerCannotAccessAdminOrCancelRescue() throws Exception {
        mockMvc.perform(post("/api/rescue/cancel/99999")
                        .with(SecurityMockMvcRequestPostProcessors.user("customer1").roles("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"test\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/dashboard-summary")
                        .with(SecurityMockMvcRequestPostProcessors.user("customer1").roles("CUSTOMER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/index.html")
                        .with(SecurityMockMvcRequestPostProcessors.user("customer1").roles("CUSTOMER")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/shop/products")
                        .with(SecurityMockMvcRequestPostProcessors.user("customer1").roles("CUSTOMER")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/adoption/list")
                        .with(SecurityMockMvcRequestPostProcessors.user("customer1").roles("CUSTOMER")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/payment/settings")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin").roles("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void adminCannotModifyStaffPasswordAndDoctorOneTimePasswordWorks() throws Exception {
        String uname = "junit_doc_" + System.currentTimeMillis();
        employeeRepo.findByUsername(uname).ifPresent(employeeRepo::delete);

        try {
            // Admin modify_password endpoint was removed
            int statusCode = mockMvc.perform(post("/api/admin/modify_password")
                            .with(SecurityMockMvcRequestPostProcessors.user("admin").roles("ADMIN"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"role\":\"doctor\",\"id\":\"1\",\"newPassword\":\"hacked\"}"))
                    .andReturn()
                    .getResponse()
                    .getStatus();
            assertTrue(statusCode == 404 || statusCode == 405, "Expected 404/405 but got " + statusCode);

            // Admin creates Doctor with initial credentials
            mockMvc.perform(post("/api/admin/doctor")
                            .with(SecurityMockMvcRequestPostProcessors.user("admin").roles("ADMIN"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"JUnit Doc\",\"specialty\":\"Dog\",\"phone\":\"01711112222\",\"location\":\"Dhaka\",\"username\":\"" + uname + "\",\"password\":\"init1234\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success", is(true)));

            // Doctor /api/auth/me initially shows passwordChanged = false
            mockMvc.perform(get("/api/auth/me")
                            .with(SecurityMockMvcRequestPostProcessors.user(uname).roles("DOCTOR")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.passwordChanged", is(false)));

            // 1st Doctor password change succeeds
            mockMvc.perform(post("/api/auth/change-password")
                            .with(SecurityMockMvcRequestPostProcessors.user(uname).roles("DOCTOR"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"currentPassword\":\"init1234\",\"newPassword\":\"next5678\",\"confirmPassword\":\"next5678\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success", is(true)))
                    .andExpect(jsonPath("$.passwordChanged", is(true)));

            // /api/auth/me now reports passwordChanged = true
            mockMvc.perform(get("/api/auth/me")
                            .with(SecurityMockMvcRequestPostProcessors.user(uname).roles("DOCTOR")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.passwordChanged", is(true)));

            // 2nd Doctor password change is blocked
            mockMvc.perform(post("/api/auth/change-password")
                            .with(SecurityMockMvcRequestPostProcessors.user(uname).roles("DOCTOR"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"currentPassword\":\"next5678\",\"newPassword\":\"third999\",\"confirmPassword\":\"third999\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success", is(false)))
                    .andExpect(jsonPath("$.passwordChanged", is(true)))
                    .andExpect(jsonPath("$.message", containsString("already been changed")));

            // Admin deletes Doctor
            Employee created = employeeRepo.findByUsername(uname).orElseThrow();
            mockMvc.perform(post("/api/admin/delete_doctor")
                            .with(SecurityMockMvcRequestPostProcessors.user("admin").roles("ADMIN"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"id\":\"" + created.getId() + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success", is(true)));
        } finally {
            employeeRepo.findByUsername(uname).ifPresent(employeeRepo::delete);
        }
    }

    @Test
    void rescueOneTimePasswordAndAdminDeleteWork() throws Exception {
        String uname = "junit_rescue_" + System.currentTimeMillis();
        rescueRepo.findByUsername(uname).ifPresent(rescueRepo::delete);

        try {
            // Admin creates Rescue Member with initial credentials
            mockMvc.perform(post("/api/admin/add_rescue")
                            .with(SecurityMockMvcRequestPostProcessors.user("admin").roles("ADMIN"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"JUnit Rescue\",\"phone\":\"01733334444\",\"location\":\"Dhaka\",\"username\":\"" + uname + "\",\"password\":\"init1234\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success", is(true)));

            // Rescue /api/auth/me initially shows passwordChanged = false
            mockMvc.perform(get("/api/auth/me")
                            .with(SecurityMockMvcRequestPostProcessors.user(uname).roles("RESCUE")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.passwordChanged", is(false)));

            // 1st Rescue password change succeeds
            mockMvc.perform(post("/api/auth/change-password")
                            .with(SecurityMockMvcRequestPostProcessors.user(uname).roles("RESCUE"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"currentPassword\":\"init1234\",\"newPassword\":\"next5678\",\"confirmPassword\":\"next5678\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success", is(true)))
                    .andExpect(jsonPath("$.passwordChanged", is(true)));

            // 2nd Rescue password change is blocked
            mockMvc.perform(post("/api/auth/change-password")
                            .with(SecurityMockMvcRequestPostProcessors.user(uname).roles("RESCUE"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"currentPassword\":\"next5678\",\"newPassword\":\"third999\",\"confirmPassword\":\"third999\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success", is(false)))
                    .andExpect(jsonPath("$.passwordChanged", is(true)))
                    .andExpect(jsonPath("$.message", containsString("already been changed")));

            // Admin deletes Rescue Member
            RescueTeam created = rescueRepo.findByUsername(uname).orElseThrow();
            mockMvc.perform(post("/api/admin/delete_rescue")
                            .with(SecurityMockMvcRequestPostProcessors.user("admin").roles("ADMIN"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"id\":\"" + created.getId() + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success", is(true)));
        } finally {
            rescueRepo.findByUsername(uname).ifPresent(rescueRepo::delete);
        }
    }
}
