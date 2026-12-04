package com.petscare.controller;

import com.petscare.entity.EmergencyApplication;
import com.petscare.entity.Employee;
import com.petscare.entity.RescueTeam;
import com.petscare.entity.Treatment;
import com.petscare.repository.EmergencyApplicationRepository;
import com.petscare.repository.EmployeeRepository;
import com.petscare.repository.RescueTeamRepository;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/doctor")
public class DoctorController {

    private static final Logger logger = LoggerFactory.getLogger(DoctorController.class);

    @Autowired
    private EmergencyApplicationRepository emergencyRepo;
    @Autowired
    private TreatmentRepository treatmentRepo;
    @Autowired
    private RescueTeamRepository rescueRepo;
    @Autowired
    private EmployeeRepository employeeRepo;

    private boolean isAdmin(Authentication auth) {
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    /**
     * Resolves the doctor ID exclusively from the authenticated session unless caller is ADMIN.
     */
    private Integer resolveDoctorId(Integer requestedDoctorId, Authentication auth) {
        if (auth == null || !auth.isAuthenticated()) {
            return null;
        }
        if (isAdmin(auth) && requestedDoctorId != null && requestedDoctorId > 0) {
            return requestedDoctorId;
        }
        return employeeRepo.findByUsername(auth.getName())
                .map(Employee::getId)
                .orElse(null);
    }

    private Map<String, Object> buildCaseMap(EmergencyApplication app, Treatment t, boolean includePatientFields) {
        Map<String, Object> map = new HashMap<>();
        map.put("id", app.getId());
        map.put("applicant", app.getApplicantName() != null ? app.getApplicantName() : "Anonymous");
        map.put("phone", app.getPhone() != null ? app.getPhone() : "");
        map.put("category", app.getAnimalCategory() != null ? app.getAnimalCategory() : "Other");
        map.put("desc", app.getDescription() != null ? app.getDescription() : "");
        map.put("location", app.getLocation() != null ? app.getLocation() : "");
        map.put("area", app.getArea() != null ? app.getArea() : "");
        map.put("image", app.getImageBase64() != null ? app.getImageBase64() : "");
        map.put("status", (t != null && t.getStatus() != null) ? t.getStatus() : "New");
        if (t != null) {
            map.put("doctorId", t.getDoctorId());
            if (includePatientFields) {
                map.put("treatmentId", t.getId());
                map.put("medicine", t.getMedicineAssigned() != null ? t.getMedicineAssigned() : "");
                map.put("notes", t.getNotes() != null ? t.getNotes() : "");
            }
        }
        return map;
    }

    @GetMapping("/cases")
    public List<Map<String, Object>> getCases(
            @RequestParam(value = "doctorId", required = false) Integer doctorId,
            Authentication auth) {
        Integer resolvedDoctorId = resolveDoctorId(doctorId, auth);
        if (resolvedDoctorId == null && !isAdmin(auth)) {
            return List.of();
        }
        List<Treatment> candidateTreatments = treatmentRepo.findDoctorQueueCases().stream()
                .filter(t -> {
                    if ("Under Treatment".equalsIgnoreCase(t.getStatus())
                            && t.getDoctorId() != null
                            && resolvedDoctorId != null
                            && !resolvedDoctorId.equals(t.getDoctorId())) {
                        return false;
                    }
                    return t.getEmergencyAppId() != null;
                })
                .toList();

        if (candidateTreatments.isEmpty()) {
            return List.of();
        }

        List<Integer> appIds = candidateTreatments.stream()
                .map(Treatment::getEmergencyAppId)
                .distinct()
                .toList();
        Map<Integer, EmergencyApplication> appMap = emergencyRepo.findAllById(appIds).stream()
                .collect(Collectors.toMap(EmergencyApplication::getId, a -> a, (a, b) -> a));

        List<Map<String, Object>> result = new ArrayList<>();
        for (Treatment t : candidateTreatments) {
            EmergencyApplication app = appMap.get(t.getEmergencyAppId());
            if (app != null) {
                result.add(buildCaseMap(app, t, false));
            }
        }
        return result;
    }

    @GetMapping("/my_patients")
    public List<Map<String, Object>> getMyPatients(
            @RequestParam(value = "doctorId", required = false) Integer doctorId,
            Authentication auth) {
        Integer resolvedDoctorId = resolveDoctorId(doctorId, auth);
        if (resolvedDoctorId == null) {
            return List.of();
        }
        List<Treatment> treatments = treatmentRepo.findByDoctorIdOrderByIdDesc(resolvedDoctorId);
        if (treatments.isEmpty()) {
            return List.of();
        }

        List<Integer> appIds = treatments.stream()
                .map(Treatment::getEmergencyAppId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        Map<Integer, EmergencyApplication> appMap = appIds.isEmpty() ? Map.of() : emergencyRepo.findAllById(appIds).stream()
                .collect(Collectors.toMap(EmergencyApplication::getId, a -> a, (a, b) -> a));

        return treatments.stream()
                .map(t -> {
                    EmergencyApplication app = t.getEmergencyAppId() != null ? appMap.get(t.getEmergencyAppId()) : null;
                    return app != null ? buildCaseMap(app, t, true) : null;
                })
                .filter(item -> item != null)
                .collect(Collectors.toList());
    }

    @PostMapping("/assign_to_me")
    public ResponseEntity<?> assignToMe(@RequestBody Map<String, String> payload, Authentication auth) {
        try {
            Integer doctorId = resolveDoctorId(null, auth);
            if (doctorId == null) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("success", false, "message", "Doctor session not found. Please log in again."));
            }
            Integer caseId = Integer.parseInt(payload.get("caseId"));
            if (!emergencyRepo.existsById(caseId)) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Case not found."));
            }

            Optional<Treatment> existingOpt = treatmentRepo.findByEmergencyAppId(caseId);
            if (existingOpt.isPresent()) {
                Treatment existing = existingOpt.get();
                if (!isAdmin(auth)
                        && "Under Treatment".equalsIgnoreCase(existing.getStatus())
                        && existing.getDoctorId() != null
                        && !doctorId.equals(existing.getDoctorId())) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN)
                            .body(Map.of("success", false, "message", "This case is already assigned to another doctor."));
                }
            }

            Treatment t = existingOpt.orElseGet(() -> {
                Treatment created = new Treatment();
                created.setEmergencyAppId(caseId);
                return created;
            });
            t.setDoctorId(doctorId);
            t.setStatus("Under Treatment");
            treatmentRepo.save(t);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            logger.error("Failed to assign case to doctor", e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Could not assign case."));
        }
    }

    @PostMapping("/save_notes")
    public ResponseEntity<?> saveNotes(@RequestBody Map<String, String> payload, Authentication auth) {
        try {
            Integer doctorId = resolveDoctorId(null, auth);
            Integer treatmentId = Integer.parseInt(payload.get("treatmentId"));
            Optional<Treatment> tOpt = treatmentRepo.findById(treatmentId);
            if (tOpt.isPresent()) {
                Treatment t = tOpt.get();
                if (!isAdmin(auth) && (doctorId == null || !doctorId.equals(t.getDoctorId()))) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN)
                            .body(Map.of("success", false, "message", "You are not assigned to this patient."));
                }
                t.setNotes(InputValidator.sanitizeText(payload.get("notes"), 4000));
                treatmentRepo.save(t);
                return ResponseEntity.ok(Map.of("success", true));
            }
        } catch (Exception e) {
            logger.error("Failed to save notes", e);
        }
        return ResponseEntity.ok(Map.of("success", false, "message", "Could not save notes."));
    }

    @PostMapping("/request_rescue")
    public ResponseEntity<?> requestRescue(@RequestBody Map<String, String> payload, Authentication auth) {
        try {
            Integer doctorId = resolveDoctorId(null, auth);
            Integer id = Integer.parseInt(payload.get("id"));
            Optional<EmergencyApplication> appOpt = emergencyRepo.findById(id);
            if (appOpt.isPresent()) {
                EmergencyApplication app = appOpt.get();

                List<RescueTeam> allRescue = rescueRepo.findAll();
                String appLoc = app.getLocation() != null ? app.getLocation().trim().toLowerCase() : "";

                List<RescueTeam> sameDistrict = allRescue.stream()
                        .filter(r -> {
                            String rLoc = r.getLocation() != null ? r.getLocation().trim().toLowerCase() : "";
                            return !appLoc.isEmpty() && !rLoc.isEmpty()
                                    && (rLoc.contains(appLoc) || appLoc.contains(rLoc));
                        })
                        .toList();

                RescueTeam rescueMember;
                if (sameDistrict.isEmpty()) {
                    if (!allRescue.isEmpty()) {
                        rescueMember = allRescue.get(0);
                    } else {
                        return ResponseEntity.ok(Map.of("success", false,
                                "message", "No rescue team available in this district."));
                    }
                } else {
                    rescueMember = sameDistrict.get(0);
                }

                app.setAssignedRescueId(rescueMember.getId());
                emergencyRepo.save(app);

                Optional<Treatment> tOpt = treatmentRepo.findByEmergencyAppId(id);
                Treatment treatment = tOpt.orElseGet(() -> {
                    Treatment created = new Treatment();
                    created.setEmergencyAppId(id);
                    return created;
                });
                treatment.setRescueId(rescueMember.getId());
                if (doctorId != null) {
                    treatment.setDoctorId(doctorId);
                }
                treatment.setStatus("RescueRequested");
                treatmentRepo.save(treatment);

                try {
                    String msg = "PetsCare URGENT: Doctor requested rescue for " + app.getAnimalCategory() +
                            " at " + app.getArea() + ", " + app.getLocation() +
                            ". Contact: " + app.getPhone();
                    SMSService.sendSMS(rescueMember.getPhone(), msg);
                } catch (Exception smsEx) {
                    logger.warn("Rescue SMS failed: {}", smsEx.getMessage());
                }

                return ResponseEntity.ok(Map.of("success", true, "message",
                        "Rescue team (" + rescueMember.getFirstName() + ") notified"));
            }
        } catch (Exception e) {
            logger.error("Failed to request rescue", e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Could not request rescue."));
        }
        return ResponseEntity.ok(Map.of("success", false, "message", "Emergency application not found"));
    }
}
