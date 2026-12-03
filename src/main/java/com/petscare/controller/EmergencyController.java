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
import com.petscare.utils.SMSService;
import org.springframework.beans.factory.annotation.Autowired;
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
            String area = payload.get("area");
            String category = payload.get("animalCategory");

            // 1. Find Rescue Team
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

            // 2. Save Application tagged with authenticated Customer when applicable
            EmergencyApplication app = new EmergencyApplication();
            app.setApplicantName(payload.get("applicantName"));
            app.setPhone(payload.get("phone"));
            app.setAnimalCategory(category);
            app.setDescription(payload.get("description"));
            app.setLocation(payload.get("location"));
            app.setArea(area);
            app.setImageBase64(payload.get("image"));
            if (assignedRescue != null) {
                app.setAssignedRescueId(assignedRescue.getId());
            }
            if (auth != null && auth.isAuthenticated()) {
                customerRepo.findByUsername(auth.getName()).ifPresent(c -> app.setCustomerId(c.getId()));
            }
            emergencyRepo.save(app);

            // 3. Create Treatment — assign rescue now, doctor assigned AFTER rescue completes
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
            responseMap.put("category", category);
            responseMap.put("assignedRescueName", rescueName);
            responseMap.put("assignedRescuePhone", rescuePhone);
            responseMap.put("assignedRescueLocation", rescueLocation);
            responseMap.put("assignedRescueStatus", rescueStatus);
            responseMap.put("assignedDoctorName", "Assigned after Rescue Team marks as Rescued");
            responseMap.put("assignedDoctorSpecialty", "Based on pet condition");
            responseMap.put("assignedDoctorPhone", "-");

            return ResponseEntity.ok(responseMap);
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.ok(Map.of("success", false, "message", e.getMessage()));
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
            Optional<EmergencyApplication> appOpt = emergencyRepo.findById(id);
            if (appOpt.isEmpty()) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Emergency request not found."));
            }
            EmergencyApplication app = appOpt.get();

            if (!isOwnerOrAdmin(app.getCustomerId(), app.getPhone(), auth, customerRepo)) {
                return ResponseEntity.ok(Map.of("success", false, "message", "You can only cancel your own emergency request."));
            }

            Treatment t = treatmentRepo.findByEmergencyAppId(id).orElseGet(() -> {
                Treatment created = new Treatment();
                created.setEmergencyAppId(id);
                created.setRescueId(app.getAssignedRescueId());
                return created;
            });

            String currentStatus = t.getStatus() != null ? t.getStatus() : "Emergency Submitted";
            if (!isCancellableStatus(currentStatus)) {
                return ResponseEntity.ok(Map.of(
                        "success", false,
                        "message", "Cannot cancel request when status is \"" + currentStatus + "\"."));
            }

            t.setStatus("Cancelled");
            String existingNotes = t.getNotes() != null ? t.getNotes().trim() : "";
            t.setNotes(existingNotes.isEmpty() ? "Cancelled by applicant" : existingNotes + " | Cancelled by applicant");
            treatmentRepo.save(t);

            Integer rescueId = t.getRescueId() != null ? t.getRescueId() : app.getAssignedRescueId();
            if (rescueId != null) {
                rescueRepo.findById(rescueId).ifPresent(r -> {
                    if (r.getPhone() != null && !r.getPhone().isBlank()) {
                        try {
                            SMSService.sendSMS(r.getPhone(),
                                    "PetsCare Notice: Emergency request #" + id + " (" + app.getAnimalCategory()
                                            + ") was cancelled by the applicant.");
                        } catch (Exception smsEx) {
                            System.err.println("Cancel SMS skip: " + smsEx.getMessage());
                        }
                    }
                });
            }

            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "Emergency request #" + id + " has been cancelled.",
                    "status", "Cancelled"));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.ok(Map.of("success", false, "message", "Error cancelling request: " + e.getMessage()));
        }
    }
}
