package com.petscare.controller;

import com.petscare.entity.Employee;
import com.petscare.entity.Treatment;
import com.petscare.repository.EmergencyApplicationRepository;
import com.petscare.repository.EmployeeRepository;
import com.petscare.repository.TreatmentRepository;
import com.petscare.security.InputValidator;
import com.petscare.utils.SMSService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/treatment")
public class TreatmentController {

    private static final Logger logger = LoggerFactory.getLogger(TreatmentController.class);

    @Autowired
    private TreatmentRepository treatmentRepo;

    @Autowired
    private EmergencyApplicationRepository emergencyRepo;

    @Autowired
    private EmployeeRepository employeeRepo;

    private boolean isAdmin(Authentication auth) {
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private Integer resolveDoctorId(Authentication auth) {
        if (auth == null || !auth.isAuthenticated()) {
            return null;
        }
        return employeeRepo.findByUsername(auth.getName())
                .map(Employee::getId)
                .orElse(null);
    }

    @GetMapping("/get_treatment")
    public ResponseEntity<?> getTreatment(@RequestParam("appId") Integer appId, Authentication auth) {
        Optional<Treatment> treatment = treatmentRepo.findByEmergencyAppId(appId);
        if (treatment.isPresent()) {
            Treatment t = treatment.get();
            Integer callerDoctorId = resolveDoctorId(auth);
            if (!isAdmin(auth) && t.getDoctorId() != null
                    && (callerDoctorId == null || !callerDoctorId.equals(t.getDoctorId()))) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("success", false, "message", "Access denied."));
            }
            return ResponseEntity.ok(Map.of(
                    "id", t.getId(),
                    "status", t.getStatus() != null ? t.getStatus() : "",
                    "medicine", t.getMedicineAssigned() != null ? t.getMedicineAssigned() : "",
                    "notes", t.getNotes() != null ? t.getNotes() : ""));
        }
        return ResponseEntity.ok(Map.of());
    }

    @PostMapping("/update_status")
    public ResponseEntity<?> updateStatus(@RequestBody Map<String, String> payload, Authentication auth) {
        try {
            Integer id = Integer.parseInt(payload.get("treatmentId"));
            String newStatus = InputValidator.sanitizeSingleLine(payload.get("status"), 50);
            if (!InputValidator.ALLOWED_TREATMENT_STATUSES.contains(newStatus)) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Invalid treatment status."));
            }

            Optional<Treatment> tOpt = treatmentRepo.findById(id);
            if (tOpt.isPresent()) {
                Treatment t = tOpt.get();
                Integer callerDoctorId = resolveDoctorId(auth);
                if (!isAdmin(auth) && (callerDoctorId == null || !callerDoctorId.equals(t.getDoctorId()))) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN)
                            .body(Map.of("success", false, "message", "You are not assigned to this treatment."));
                }

                t.setStatus(newStatus);
                t.setNotes(InputValidator.sanitizeText(payload.get("notes"), 4000));
                treatmentRepo.save(t);

                if ("Completed".equalsIgnoreCase(newStatus)) {
                    try {
                        var app = emergencyRepo.findById(t.getEmergencyAppId()).orElse(null);
                        if (app != null && app.getPhone() != null) {
                            String msg = "PetsCare: Great news! Your " + app.getAnimalCategory() +
                                    " has been treated and is now healthy. You can collect your pet. Thank you!";
                            SMSService.sendSMS(app.getPhone(), msg);
                        }
                    } catch (Exception smsEx) {
                        logger.warn("Failed to send healthy notification SMS: {}", smsEx.getMessage());
                    }
                }

                return ResponseEntity.ok(Map.of("success", true));
            }
        } catch (Exception e) {
            logger.error("Failed to update treatment status", e);
        }
        return ResponseEntity.ok(Map.of("success", false, "message", "Could not update treatment status."));
    }

    @PostMapping("/assign_medicine")
    public ResponseEntity<?> assignMedicine(@RequestBody Map<String, String> payload, Authentication auth) {
        try {
            Integer id = Integer.parseInt(payload.get("treatmentId"));
            Optional<Treatment> tOpt = treatmentRepo.findById(id);
            if (tOpt.isPresent()) {
                Treatment t = tOpt.get();
                Integer callerDoctorId = resolveDoctorId(auth);
                if (!isAdmin(auth)) {
                    if (callerDoctorId == null
                            || (t.getDoctorId() != null && !callerDoctorId.equals(t.getDoctorId()))) {
                        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                .body(Map.of("success", false, "message", "You are not assigned to this treatment."));
                    }
                    t.setDoctorId(callerDoctorId);
                }

                t.setMedicineAssigned(InputValidator.sanitizeText(payload.get("medicine"), 1000));
                t.setNotes(InputValidator.sanitizeText(payload.get("notes"), 4000));
                t.setStatus("Under Treatment");
                treatmentRepo.save(t);
                return ResponseEntity.ok(Map.of("success", true));
            }
        } catch (Exception e) {
            logger.error("Failed to assign medicine", e);
        }
        return ResponseEntity.ok(Map.of("success", false, "message", "Could not assign medicine."));
    }
}
