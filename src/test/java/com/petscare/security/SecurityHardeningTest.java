package com.petscare.security;

import com.petscare.entity.Customer;
import com.petscare.entity.Donation;
import com.petscare.entity.EmergencyApplication;
import com.petscare.entity.Employee;
import com.petscare.entity.Order;
import com.petscare.entity.Product;
import com.petscare.entity.RescueTeam;
import com.petscare.entity.Treatment;
import com.petscare.repository.CustomerRepository;
import com.petscare.repository.DonationRepository;
import com.petscare.repository.EmergencyApplicationRepository;
import com.petscare.repository.EmployeeRepository;
import com.petscare.repository.OrderRepository;
import com.petscare.repository.ProductRepository;
import com.petscare.repository.RescueTeamRepository;
import com.petscare.repository.TreatmentRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Date;
import java.util.UUID;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
public class SecurityHardeningTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private CustomerRepository customerRepo;
    @Autowired
    private EmployeeRepository employeeRepo;
    @Autowired
    private RescueTeamRepository rescueRepo;
    @Autowired
    private ProductRepository productRepo;
    @Autowired
    private OrderRepository orderRepo;
    @Autowired
    private DonationRepository donationRepo;
    @Autowired
    private EmergencyApplicationRepository emergencyRepo;
    @Autowired
    private TreatmentRepository treatmentRepo;

    private MockHttpServletRequestBuilder postWithCsrf(String url) throws Exception {
        Cookie xsrf = mockMvc.perform(get("/api/auth/csrf"))
                .andReturn()
                .getResponse()
                .getCookie("XSRF-TOKEN");
        assertNotNull(xsrf, "XSRF-TOKEN cookie must be present");
        return post(url).cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue());
    }

    @Test
    void securityHeadersArePresent() throws Exception {
        mockMvc.perform(get("/login.html"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().exists("Content-Security-Policy"))
                .andExpect(header().exists("Referrer-Policy"));
    }

    @Test
    void csrfRejectsRequestsWithoutTokenAndAllowsDoubleSubmitCookie() throws Exception {
        mockMvc.perform(post("/api/shop/checkout")
                        .with(SecurityMockMvcRequestPostProcessors.user("customer1").roles("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/doctor")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(cookie().exists("XSRF-TOKEN"));

        // Mismatched X-XSRF-TOKEN header must also be rejected
        Cookie xsrf = mockMvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(xsrf);
        mockMvc.perform(post("/api/shop/checkout")
                        .cookie(xsrf)
                        .header("X-XSRF-TOKEN", "wrong-token")
                        .with(SecurityMockMvcRequestPostProcessors.user("customer1").roles("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void registrationEnforcesPasswordPolicyAndBcryptHashing() throws Exception {
        String uname = "sec_cust_" + System.currentTimeMillis();
        try {
            // Weak password (< 8 chars) rejected
            mockMvc.perform(postWithCsrf("/api/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"firstName\":\"Test\",\"lastName\":\"User\",\"username\":\"" + uname + "\",\"password\":\"1234\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success", is(false)));

            // Strong password succeeds & saves BCrypt hash
            mockMvc.perform(postWithCsrf("/api/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"firstName\":\"Test\",\"lastName\":\"User\",\"username\":\"" + uname + "\",\"phone\":\"01711223344\",\"password\":\"StrongPass1\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success", is(true)));

            Customer saved = customerRepo.findByUsername(uname).orElseThrow();
            assertNotEquals("StrongPass1", saved.getPassword());
            assertTrue(InputValidator.isBcryptHash(saved.getPassword()));
            assertTrue(passwordEncoder.matches("StrongPass1", saved.getPassword()));

            // Login with BCrypt password succeeds
            mockMvc.perform(postWithCsrf("/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"" + uname + "\",\"password\":\"StrongPass1\",\"type\":\"customer\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success", is(true)));
        } finally {
            customerRepo.findByUsername(uname).ifPresent(customerRepo::delete);
        }
    }

    @Test
    void roleIsolationAndEmployeePortalAccess() throws Exception {
        mockMvc.perform(get("/api/employee/orders/list")
                        .with(SecurityMockMvcRequestPostProcessors.user("customer1").roles("CUSTOMER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/donation/list")
                        .with(SecurityMockMvcRequestPostProcessors.user("customer1").roles("CUSTOMER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/payment/test/latest-order")
                        .with(SecurityMockMvcRequestPostProcessors.user("customer1").roles("CUSTOMER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/doctor/cases")
                        .with(SecurityMockMvcRequestPostProcessors.user("emp16").roles("EMPLOYEE")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/employee/orders/list")
                        .with(SecurityMockMvcRequestPostProcessors.user("emp16").roles("EMPLOYEE")))
                .andExpect(status().isOk());
    }

    @Test
    void idorProtectionsBlockCrossUserDoctorAndRescueAccess() throws Exception {
        long ts = System.currentTimeMillis();
        Employee docA = new Employee();
        docA.setFirstName("DocA");
        docA.setLastName("Test");
        docA.setUsername("sec_doc_a_" + ts);
        docA.setPassword(passwordEncoder.encode("StrongPass1"));
        docA.setRole("Doctor");

        Employee docB = new Employee();
        docB.setFirstName("DocB");
        docB.setLastName("Test");
        docB.setUsername("sec_doc_b_" + ts);
        docB.setPassword(passwordEncoder.encode("StrongPass1"));
        docB.setRole("Doctor");

        RescueTeam resA = new RescueTeam();
        resA.setFirstName("ResA");
        resA.setLastName("Test");
        resA.setUsername("sec_res_a_" + ts);
        resA.setPassword(passwordEncoder.encode("StrongPass1"));
        resA.setStatus("Active");

        RescueTeam resB = new RescueTeam();
        resB.setFirstName("ResB");
        resB.setLastName("Test");
        resB.setUsername("sec_res_b_" + ts);
        resB.setPassword(passwordEncoder.encode("StrongPass1"));
        resB.setStatus("Active");

        EmergencyApplication app = new EmergencyApplication();
        app.setApplicantName("Test Owner");
        app.setPhone("01799998888");
        app.setAnimalCategory("Cat");
        app.setLocation("Dhaka");
        app.setArea("Mirpur");

        Treatment treatment = null;
        try {
            docA = employeeRepo.save(docA);
            docB = employeeRepo.save(docB);
            resA = rescueRepo.save(resA);
            resB = rescueRepo.save(resB);
            app.setAssignedRescueId(resA.getId());
            app = emergencyRepo.save(app);

            treatment = new Treatment();
            treatment.setEmergencyAppId(app.getId());
            treatment.setRescueId(resA.getId());
            treatment.setDoctorId(docA.getId());
            treatment.setStatus("Under Treatment");
            treatment = treatmentRepo.save(treatment);

            // Rescue B cannot view Rescue A's missions or complete Rescue A's mission
            mockMvc.perform(get("/api/rescue/" + resA.getId() + "/missions")
                            .with(SecurityMockMvcRequestPostProcessors.user(resB.getUsername()).roles("RESCUE")))
                    .andExpect(status().isForbidden());

            mockMvc.perform(postWithCsrf("/api/rescue/complete/" + app.getId())
                            .with(SecurityMockMvcRequestPostProcessors.user(resB.getUsername()).roles("RESCUE")))
                    .andExpect(status().isForbidden());

            // Doctor B cannot overwrite Doctor A's notes or steal treatment
            mockMvc.perform(postWithCsrf("/api/doctor/save_notes")
                            .with(SecurityMockMvcRequestPostProcessors.user(docB.getUsername()).roles("DOCTOR"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"treatmentId\":\"" + treatment.getId() + "\",\"notes\":\"tampered\"}"))
                    .andExpect(status().isForbidden());

            mockMvc.perform(postWithCsrf("/api/doctor/assign_to_me")
                            .with(SecurityMockMvcRequestPostProcessors.user(docB.getUsername()).roles("DOCTOR"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"caseId\":\"" + app.getId() + "\",\"doctorId\":\"" + docB.getId() + "\"}"))
                    .andExpect(status().isForbidden());

            // Unrelated customer cannot track by ID alone
            mockMvc.perform(postWithCsrf("/api/track")
                            .with(SecurityMockMvcRequestPostProcessors.user("customer1").roles("CUSTOMER"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"id\":\"" + app.getId() + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success", is(false)));
        } finally {
            if (treatment != null && treatment.getId() != null) treatmentRepo.deleteById(treatment.getId());
            if (app.getId() != null) emergencyRepo.deleteById(app.getId());
            if (docA.getId() != null) employeeRepo.deleteById(docA.getId());
            if (docB.getId() != null) employeeRepo.deleteById(docB.getId());
            if (resA.getId() != null) rescueRepo.deleteById(resA.getId());
            if (resB.getId() != null) rescueRepo.deleteById(resB.getId());
        }
    }

    @Test
    void paymentBypassAndClientPriceTamperingAreBlocked() throws Exception {
        Product p = new Product();
        p.setName("Security Test Treat " + System.currentTimeMillis());
        p.setCategory("Food");
        p.setPrice(500.0);
        p.setQuantity(10);
        Order createdOrder = null;
        Donation createdDonation = null;

        try {
            p = productRepo.save(p);

            // Attempt checkout with client-tampered total=0.01 and price=0.01
            String itemsJson = "[{\"id\":" + p.getId() + ",\"name\":\"Fake\",\"price\":0.01,\"quantity\":2}]";
            String checkoutBody = "{\"name\":\"Buyer Test\",\"phone\":\"01712345678\",\"location\":\"Dhaka\",\"paymentMethod\":\"COD\",\"total\":0.01,\"items\":"
                    + new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(itemsJson) + "}";

            mockMvc.perform(postWithCsrf("/api/shop/checkout")
                            .with(SecurityMockMvcRequestPostProcessors.user("customer1").roles("CUSTOMER"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(checkoutBody))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success", is(true)));

            createdOrder = orderRepo.findTop5ByOrderByIdDesc().stream()
                    .filter(o -> "Buyer Test".equals(o.getCustomerName()))
                    .findFirst()
                    .orElseThrow();

            // Must calculate 2 * 500.0 = 1000.0 on server, ignoring client 0.01!
            assertEquals(1000.0, createdOrder.getTotalAmount(), 0.001);
            Product updatedProduct = productRepo.findById(p.getId()).orElseThrow();
            assertEquals(8, updatedProduct.getQuantity());

            // Forged payment success callback without val_id must NOT mark Paid
            mockMvc.perform(get("/api/payment/success")
                            .param("tran_id", createdOrder.getTransactionId()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/shop.html?error=MissingParameters"));

            // Forged payment success callback with fake val_id must fail SSLCommerz verification
            mockMvc.perform(get("/api/payment/success")
                            .param("tran_id", createdOrder.getTransactionId())
                            .param("val_id", "FORGED_VAL_ID"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/shop.html?error=PaymentValidationFailed"));

            Order afterForged = orderRepo.findById(createdOrder.getId()).orElseThrow();
            assertNotEquals("Paid", afterForged.getPaymentStatus());

            // Forged donation success callback without val_id must NOT mark Successful
            createdDonation = new Donation();
            createdDonation.setDonorName("Test Donor");
            createdDonation.setPhone("01711111111");
            createdDonation.setAmount(250.0);
            createdDonation.setPurpose("Care");
            createdDonation.setTransactionId("DON_" + UUID.randomUUID());
            createdDonation.setStatus("Pending");
            createdDonation.setDate(new Date());
            createdDonation = donationRepo.save(createdDonation);

            mockMvc.perform(post("/api/donation/success")
                            .param("tran_id", createdDonation.getTransactionId()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/index.html?donation=failed"));

            Donation afterDonation = donationRepo.findById(createdDonation.getId()).orElseThrow();
            assertEquals("Pending", afterDonation.getStatus());

            // Payment settings endpoint must never leak storePassword
            mockMvc.perform(get("/api/payment/settings")
                            .with(SecurityMockMvcRequestPostProcessors.user("admin").roles("ADMIN")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.storePassword", is("")));
        } finally {
            if (createdOrder != null && createdOrder.getId() != null) orderRepo.deleteById(createdOrder.getId());
            if (createdDonation != null && createdDonation.getId() != null) donationRepo.deleteById(createdDonation.getId());
            if (p.getId() != null) productRepo.deleteById(p.getId());
        }
    }

    @Test
    void inputValidatorBlocksSvgXssAndWeakPasswords() {
        assertFalse(InputValidator.isValidOptionalImage("data:image/svg+xml;base64,PHN2Zz4="));
        assertFalse(InputValidator.isValidOptionalImage("javascript:alert(1)"));
        assertTrue(InputValidator.isValidOptionalImage("data:image/png;base64,iVBORw0KGgo="));
        assertTrue(InputValidator.isValidOptionalImage("/images/hero-pets.jpg"));

        assertFalse(InputValidator.isValidPassword("1234"));
        assertFalse(InputValidator.isValidPassword("onlyletters"));
        assertFalse(InputValidator.isValidPassword("12345678"));
        assertTrue(InputValidator.isValidPassword("SafePass1"));
    }
}
