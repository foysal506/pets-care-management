package com.petscare.controller;

import com.petscare.entity.Medicine;
import com.petscare.entity.Order;
import com.petscare.entity.Pet;
import com.petscare.repository.*;
import com.petscare.security.InputValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api")
public class ApiController {

    private static final Logger logger = LoggerFactory.getLogger(ApiController.class);

    @Autowired
    private MedicineRepository medicineRepo;
    @Autowired
    private EmergencyApplicationRepository emergencyRepo;
    @Autowired
    private TreatmentRepository treatmentRepo;
    @Autowired
    private OrderRepository orderRepo;
    @Autowired
    private PetRepository petRepo;
    @Autowired
    private CustomerRepository customerRepo;

    private boolean isStaffOrAdmin(Authentication auth) {
        return auth != null && auth.isAuthenticated() && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority())
                        || "ROLE_DOCTOR".equals(a.getAuthority())
                        || "ROLE_RESCUE".equals(a.getAuthority())
                        || "ROLE_EMPLOYEE".equals(a.getAuthority()));
    }

    @GetMapping("/medicines/list")
    public List<Medicine> getMedicines() {
        return medicineRepo.findAll();
    }

    @PostMapping("/track")
    public ResponseEntity<?> track(@RequestBody Map<String, String> payload, Authentication auth) {
        try {
            String idStr = payload.get("id");
            String name = payload.get("name");
            String phone = payload.get("phone");

            Optional<com.petscare.entity.EmergencyApplication> appOpt = Optional.empty();
            boolean searchedByNamePhone = false;

            if (idStr != null && !idStr.isBlank()) {
                try {
                    Integer id = Integer.parseInt(idStr.trim());
                    appOpt = emergencyRepo.findById(id);
                } catch (NumberFormatException e) {
                    // Ignore invalid integer format
                }
            }

            if (appOpt.isEmpty() && name != null && !name.isBlank() && phone != null && !phone.isBlank()) {
                appOpt = emergencyRepo.findTopByApplicantNameIgnoreCaseAndPhoneOrderByIdDesc(name.trim(), phone.trim());
                searchedByNamePhone = true;
            }

            if (appOpt.isEmpty()) {
                return ResponseEntity
                        .ok(Map.of("success", false, "message", "No application found with these details."));
            }

            var app = appOpt.get();

            // Prevent IDOR enumeration across unrelated customer accounts
            if (!isStaffOrAdmin(auth)) {
                boolean isOwner = EmergencyController.isOwnerOrAdmin(app.getCustomerId(), app.getPhone(), auth, customerRepo);
                boolean matchedByNameAndPhone = searchedByNamePhone
                        && name != null && phone != null
                        && app.getApplicantName() != null && app.getApplicantName().equalsIgnoreCase(name.trim())
                        && app.getPhone() != null && app.getPhone().trim().equals(phone.trim());
                if (!isOwner && !matchedByNameAndPhone) {
                    return ResponseEntity
                            .ok(Map.of("success", false, "message", "No application found with these details."));
                }
            }

            var treatment = treatmentRepo.findByEmergencyAppId(app.getId());

            String status = "Emergency Submitted";
            String updated = app.getApplicationDate() != null ? app.getApplicationDate().toString() : "N/A";

            if (treatment.isPresent()) {
                var t = treatment.get();
                status = t.getStatus() != null ? t.getStatus() : "Under Treatment";
                updated = t.getLastUpdated() != null ? t.getLastUpdated().toString() : updated;
            }

            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "id", app.getId(),
                    "status", status,
                    "updated", updated,
                    "canCancel", false));
        } catch (Exception e) {
            logger.error("Error tracking emergency application", e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Error tracking application"));
        }
    }

    @GetMapping("/employee/orders/list")
    public List<Order> getEmployeeOrders() {
        return orderRepo.findAllByOrderByIdDesc();
    }

    @PostMapping("/employee/orders/update_status")
    public ResponseEntity<?> updateOrderStatus(@RequestBody Map<String, String> payload) {
        try {
            Integer id = Integer.parseInt(payload.get("orderId"));
            String status = InputValidator.sanitizeSingleLine(payload.get("status"), 50);
            if (!InputValidator.ALLOWED_ORDER_STATUSES.contains(status)) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Invalid order status."));
            }
            Optional<Order> orderOpt = orderRepo.findById(id);
            if (orderOpt.isPresent()) {
                Order order = orderOpt.get();
                order.setStatus(status);
                orderRepo.save(order);
                return ResponseEntity.ok(Map.of("success", true));
            }
        } catch (Exception e) {
            logger.error("Error updating employee order status", e);
        }
        return ResponseEntity.ok(Map.of("success", false, "message", "Could not update order status."));
    }

    @GetMapping("/client/pets")
    public List<Pet> getClientPets() {
        return petRepo.findTop5ByOrderByIdAsc();
    }

    @GetMapping("/client/orders")
    public List<Order> getClientOrders(Authentication auth) {
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) {
            return List.of();
        }
        boolean isAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        if (isAdmin) {
            return orderRepo.findTop5ByOrderByIdDesc();
        }
        var custOpt = customerRepo.findByUsername(auth.getName());
        if (custOpt.isEmpty()) {
            return List.of();
        }
        var c = custOpt.get();
        String phone = c.getPhone() != null ? c.getPhone().trim() : "";
        String fullName = ((c.getFirstName() != null ? c.getFirstName() : "") + " "
                + (c.getLastName() != null ? c.getLastName() : "")).trim();
        return orderRepo.findAllByOrderByIdDesc().stream()
                .filter(o -> (!phone.isEmpty() && phone.equals(o.getPhone() != null ? o.getPhone().trim() : ""))
                        || (!fullName.isEmpty() && fullName.equalsIgnoreCase(o.getCustomerName() != null ? o.getCustomerName().trim() : "")))
                .limit(10)
                .toList();
    }
}
