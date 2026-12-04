package com.petscare.controller;

import com.petscare.entity.Customer;
import com.petscare.entity.EmergencyApplication;
import com.petscare.entity.Employee;
import com.petscare.entity.RescueTeam;
import com.petscare.entity.Treatment;
import com.petscare.repository.CustomerRepository;
import com.petscare.repository.EmergencyApplicationRepository;
import com.petscare.repository.EmployeeRepository;
import com.petscare.repository.RescueTeamRepository;
import com.petscare.repository.TreatmentRepository;
import com.petscare.security.InputValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/emergency")
public class EmergencyController {

    private static final Logger logger = LoggerFactory.getLogger(EmergencyController.class);

    private static final Set<String> CANCELLABLE_STATUSES = Set.of(
            "emergency submitted",
            "rescue assigned",
            "rescuerequested",
            "awaiting doctor",
            "pending",
            "assigned"
    );

    @Autowired
    private EmergencyApplicationRepository emergencyRepo;
    @Autowired
    private RescueTeamRepository rescueRepo;
    @Autowired
    private TreatmentRepository treatmentRepo;
    @Autowired
    private EmployeeRepository employeeRepo;
    @Autowired
    private CustomerRepository customerRepo;

    public static boolean isCancellableStatus(String status) {
        if (status == null || status.isBlank()) {
            return true;
        }
        return CANCELLABLE_STATUSES.contains(status.trim().toLowerCase());
    }

    public static boolean isOwnerOrAdmin(Integer appCustomerId, String appPhone, Authentication auth,
                                         CustomerRepository customerRepo) {
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) {
            return false;
        }
        boolean isAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        if (isAdmin) {
            return true;
        }
        Optional<Customer> custOpt = customerRepo.findByUsername(auth.getName());
        if (custOpt.isEmpty()) {
            return false;
        }
        Customer customer = custOpt.get();
        if (appCustomerId != null) {
            return appCustomerId.equals(customer.getId());
        }
        return customer.getPhone() != null && !customer.getPhone().isBlank()
                && appPhone != null && customer.getPhone().trim().equals(appPhone.trim());
    }

    @PostMapping("/submit")
    public ResponseEntity<?> submitEmergency(@RequestBody Map<String, String> payload, Authentication auth) {
        try {
            String applicantName = InputValidator.sanitizeSingleLine(payload.get("applicantName"), 150);
            String phone = InputValidator.sanitizeSingleLine(payload.get("phone"), 20);
            String category = InputValidator.sanitizeSingleLine(payload.get("animalCategory"), 100);
            String description = InputValidator.sanitizeText(payload.get("description"), 3000);
            String location = InputValidator.sanitizeSingleLine(payload.get("location"), 255);
            String area = InputValidator.sanitizeSingleLine(payload.get("area"), 100);
            String image = payload.get("image");

            if (applicantName.isEmpty() || !InputValidator.isValidPhone(phone) || location.isEmpty() || area.isEmpty()) {
                return ResponseEntity.ok(Map.of("success", false,
                        "message", "Applicant name, valid phone number, district, and area are required."));
            }
            if (!InputValidator.isValidOptionalImage(image)) {
                return ResponseEntity.ok(Map.of("success", false,
                        "message", "Invalid or oversized photo. Please upload a PNG/JPEG/WEBP image under 2MB."));
            }

            List<RescueTeam> rescues = rescueRepo.findByLocationContainingIgnoreCaseAndStatus(area, "Active");
            if (rescues.isEmpty()) {
                rescues = rescueRepo.findByLocationContainingIgnoreCaseAndStatus(area, "Off Duty");
            }
            if (rescues.isEmpty()) {
                rescues = rescueRepo.findAll().stream()
                        .filter(r -> "Active".equalsIgnoreCase(r.getStatus())
                                || "Off Duty".equalsIgnoreCase(r.getStatus()))
                        .collect(Collectors.toList());
            }
            RescueTeam assignedRescue = rescues.isEmpty() ? null : rescues.get(0);

            EmergencyApplication app = new EmergencyApplication();
            app.setApplicantName(applicantName);
            app.setPhone(phone);
            app.setAnimalCategory(category.isEmpty() ? "Other" : category);
            app.setDescription(description);
            app.setLocation(location);
            app.setArea(area);
            app.setImageBase64(image != null ? image.trim() : null);
            if (assignedRescue != null) {
                app.setAssignedRescueId(assignedRescue.getId());
            }
            if (auth != null && auth.isAuthenticated()) {
                customerRepo.findByUsername(auth.getName()).ifPresent(c -> app.setCustomerId(c.getId()));
            }
            emergencyRepo.save(app);

            Treatment treatment = new Treatment();
            treatment.setEmergencyAppId(app.getId());
            if (assignedRescue != null) {
                treatment.setRescueId(assignedRescue.getId());
                treatment.setStatus("Rescue Assigned");
            } else {
                treatment.setStatus("Emergency Submitted");
            }
            treatmentRepo.save(treatment);

            String rescueName = assignedRescue != null
                    ? assignedRescue.getFirstName() + " " + assignedRescue.getLastName()
                    : "No rescue available";
            String rescuePhone = assignedRescue != null ? assignedRescue.getPhone() : "-";
            String rescueLocation = assignedRescue != null ? assignedRescue.getLocation() : "-";
            String rescueStatus = assignedRescue != null ? assignedRescue.getStatus() : "-";

            Map<String, Object> responseMap = new HashMap<>();
            responseMap.put("success", true);
            responseMap.put("message", "Emergency application submitted successfully! App ID: #" + app.getId());
            responseMap.put("id", app.getId());
            responseMap.put("category", app.getAnimalCategory());
            responseMap.put("assignedRescueName", rescueName);
            responseMap.put("assignedRescuePhone", rescuePhone);
            responseMap.put("assignedRescueLocation", rescueLocation);
            responseMap.put("assignedRescueStatus", rescueStatus);
            responseMap.put("assignedDoctorName", "Assigned after Rescue Team marks as Rescued");
            responseMap.put("assignedDoctorSpecialty", "Based on pet condition");
            responseMap.put("assignedDoctorPhone", "-");

            return ResponseEntity.ok(responseMap);
        } catch (Exception e) {
            logger.error("Failed to submit emergency request", e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Could not submit emergency request."));
        }
    }

    @GetMapping("/my-requests")
    public ResponseEntity<?> getMyEmergencyRequests(Authentication auth) {
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) {
            return ResponseEntity.ok(List.of());
        }

        Optional<Customer> custOpt = customerRepo.findByUsername(auth.getName());
        List<EmergencyApplicationRepository.EmergencySummary> apps;
        if (custOpt.isPresent()) {
            Customer c = custOpt.get();
            apps = emergencyRepo.findCustomerRequests(c.getId(), c.getPhone());
        } else {
            boolean isAdmin = auth.getAuthorities().stream()
                    .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
            if (!isAdmin) {
                return ResponseEntity.ok(List.of());
            }
            apps = emergencyRepo.findAllSummariesOrderByIdDesc().stream().limit(20).toList();
        }

        if (apps.isEmpty()) {
            return ResponseEntity.ok(List.of());
        }

        List<Integer> appIds = apps.stream()
                .map(EmergencyApplicationRepository.EmergencySummary::getId)
                .toList();
        Map<Integer, Treatment> treatmentByApp = treatmentRepo.findByEmergencyAppIdIn(appIds).stream()
                .collect(Collectors.toMap(Treatment::getEmergencyAppId, t -> t, (a, b) -> a));

        List<Integer> rescueIds = apps.stream()
                .map(EmergencyApplicationRepository.EmergencySummary::getAssignedRescueId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Integer, RescueTeam> rescueMap = rescueIds.isEmpty() ? Map.of()
                : rescueRepo.findAllById(rescueIds).stream()
                        .collect(Collectors.toMap(RescueTeam::getId, r -> r, (a, b) -> a));

        List<Integer> docIds = treatmentByApp.values().stream()
                .map(Treatment::getDoctorId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Integer, Employee> docMap = docIds.isEmpty() ? Map.of()
                : employeeRepo.findAllById(docIds).stream()
                        .collect(Collectors.toMap(Employee::getId, d -> d, (a, b) -> a));

        List<Map<String, Object>> result = apps.stream().map(app -> {
            Treatment t = treatmentByApp.get(app.getId());
            String status = (t != null && t.getStatus() != null) ? t.getStatus() : "Emergency Submitted";
            Integer rId = (t != null && t.getRescueId() != null) ? t.getRescueId() : app.getAssignedRescueId();
            RescueTeam r = rId != null ? rescueMap.get(rId) : null;
            Employee d = (t != null && t.getDoctorId() != null) ? docMap.get(t.getDoctorId()) : null;

            HashMap<String, Object> row = new HashMap<>();
            row.put("id", app.getId());
            row.put("applicantName", app.getApplicantName());
            row.put("phone", app.getPhone());
            row.put("animalCategory", app.getAnimalCategory());
            row.put("description", app.getDescription());
            row.put("location", app.getLocation());
            row.put("area", app.getArea());
            row.put("applicationDate", app.getApplicationDate() != null ? app.getApplicationDate().toString() : "");
            row.put("status", status);
            row.put("rescueName", r != null ? r.getFirstName() + " " + r.getLastName() : "Pending");
            row.put("rescuePhone", r != null && r.getPhone() != null ? r.getPhone() : "-");
            row.put("doctorName", d != null ? "Dr. " + d.getFirstName() + " " + d.getLastName() : "After rescue");
            row.put("canCancel", isCancellableStatus(status));
            return row;
        }).collect(Collectors.toList());

        return ResponseEntity.ok(result);
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<?> cancelEmergency(@PathVariable("id") Integer id, Authentication auth) {
        try {
            boolean isAdmin = auth != null && auth.isAuthenticated() && auth.getAuthorities().stream()
                    .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
            boolean isRescue = auth != null && auth.isAuthenticated() && auth.getAuthorities().stream()
                    .anyMatch(a -> "ROLE_RESCUE".equals(a.getAuthority()));
            if (!isAdmin && !isRescue) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("success", false,
                        "message", "Only Rescue Team or Admin can cancel an emergency request."));
            }

            Optional<EmergencyApplication> appOpt = emergencyRepo.findById(id);
            if (appOpt.isEmpty()) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Emergency request not found."));
            }
            EmergencyApplication app = appOpt.get();

            Treatment t = treatmentRepo.findByEmergencyAppId(id).orElseGet(() -> {
                Treatment created = new Treatment();
                created.setEmergencyAppId(id);
                created.setRescueId(app.getAssignedRescueId());
                return created;
            });

            if (!isAdmin) {
                Optional<RescueTeam> callerRescue = rescueRepo.findByUsername(auth.getName());
                if (callerRescue.isEmpty()
                        || (t.getRescueId() != null && !callerRescue.get().getId().equals(t.getRescueId()))) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("success", false,
                            "message", "This emergency request is assigned to another rescue member."));
                }
            }

            String currentStatus = t.getStatus() != null ? t.getStatus() : "Emergency Submitted";
            if (!isCancellableStatus(currentStatus)) {
                return ResponseEntity.ok(Map.of(
                        "success", false,
                        "message", "Cannot cancel request when status is \"" + currentStatus + "\"."));
            }

            t.setStatus("Cancelled");
            String existingNotes = t.getNotes() != null ? t.getNotes().trim() : "";
            t.setNotes(existingNotes.isEmpty() ? "Cancelled by Rescue Team" : existingNotes + " | Cancelled by Rescue Team");
            treatmentRepo.save(t);

            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "Emergency request #" + id + " has been cancelled.",
                    "status", "Cancelled"));
        } catch (Exception e) {
            logger.error("Error cancelling emergency {}", id, e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Error cancelling request."));
        }
    }
}
