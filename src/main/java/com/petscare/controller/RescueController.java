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

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/rescue")
public class RescueController {

    private static final Logger logger = LoggerFactory.getLogger(RescueController.class);

    @Autowired
    private TreatmentRepository treatmentRepo;
    @Autowired
    private EmergencyApplicationRepository emergencyRepo;
    @Autowired
    private RescueTeamRepository rescueRepo;
    @Autowired
    private EmployeeRepository employeeRepo;

    private boolean isAdmin(Authentication auth) {
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private List<Map<String, Object>> buildMissionList(Integer rescueId) {
        List<Treatment> treatments = treatmentRepo.findByRescueIdOrderByEmergencyAppIdDesc(rescueId);
        if (treatments.isEmpty()) {
            return List.of();
        }

        List<Integer> appIds = treatments.stream()
                .map(Treatment::getEmergencyAppId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        List<Integer> docIds = treatments.stream()
                .map(Treatment::getDoctorId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();

        Map<Integer, EmergencyApplication> appMap = appIds.isEmpty() ? Map.of() : emergencyRepo.findAllById(appIds).stream()
                .collect(Collectors.toMap(EmergencyApplication::getId, a -> a, (a, b) -> a));
        Map<Integer, Employee> docMap = docIds.isEmpty() ? Map.of() : employeeRepo.findAllById(docIds).stream()
                .collect(Collectors.toMap(Employee::getId, d -> d, (a, b) -> a));

        return treatments.stream()
                .<Map<String, Object>>map(t -> {
                    EmergencyApplication app = t.getEmergencyAppId() != null ? appMap.get(t.getEmergencyAppId()) : null;
                    if (app == null) {
                        return null;
                    }
                    Map<String, Object> map = new java.util.HashMap<>();
                    map.put("id", app.getId());
                    map.put("applicant", app.getApplicantName() != null ? app.getApplicantName() : "Anonymous");
                    map.put("category", app.getAnimalCategory());
                    map.put("desc", app.getDescription() != null ? app.getDescription() : "");
                    map.put("location", app.getLocation() != null ? app.getLocation() : "");
                    map.put("area", app.getArea() != null ? app.getArea() : "");
                    map.put("phone", app.getPhone() != null ? app.getPhone() : "");
                    map.put("image", app.getImageBase64() != null ? app.getImageBase64() : "");
                    map.put("status", t.getStatus() != null ? t.getStatus() : "Rescue Assigned");
                    if (t.getDoctorId() != null) {
                        Employee d = docMap.get(t.getDoctorId());
                        if (d != null) {
                            map.put("doctorName", "Dr. " + d.getFirstName() + " " + d.getLastName());
                        }
                    }
                    return map;
                })
                .filter(item -> item != null)
                .collect(Collectors.toList());
    }

    @GetMapping("/my-missions")
    public List<Map<String, Object>> getMyMissions(Authentication authentication) {
        if (authentication == null) return List.of();
        return rescueRepo.findByUsername(authentication.getName())
                .map(r -> buildMissionList(r.getId()))
                .orElse(List.of());
    }

    @GetMapping("/{id}/missions")
    public ResponseEntity<List<Map<String, Object>>> getMissions(
            @PathVariable("id") Integer rescueId,
            Authentication auth) {
        if (auth == null || !auth.isAuthenticated()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (!isAdmin(auth)) {
            Optional<RescueTeam> callerRescue = rescueRepo.findByUsername(auth.getName());
            if (callerRescue.isEmpty() || !callerRescue.get().getId().equals(rescueId)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }
        }
        return ResponseEntity.ok(buildMissionList(rescueId));
    }

    @PostMapping("/complete/{id}")
    public ResponseEntity<?> completeRescue(@PathVariable("id") Integer emergencyId, Authentication auth) {
        try {
            if (auth == null || !auth.isAuthenticated()) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("success", false, "message", "Please log in first."));
            }
            boolean admin = isAdmin(auth);
            Optional<RescueTeam> callerRescue = rescueRepo.findByUsername(auth.getName());
            if (!admin && callerRescue.isEmpty()) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("success", false, "message", "Only Rescue Team or Admin can complete missions."));
            }

            Optional<Treatment> tOpt = treatmentRepo.findByEmergencyAppId(emergencyId);
            if (tOpt.isPresent()) {
                Treatment t = tOpt.get();
                if (!admin && t.getRescueId() != null && !callerRescue.get().getId().equals(t.getRescueId())) {
                    return ResponseEntity.status(HttpStatus.FORBIDDEN)
                            .body(Map.of("success", false, "message", "This mission is assigned to another rescue member."));
                }
                if ("Cancelled".equalsIgnoreCase(t.getStatus())) {
                    return ResponseEntity.ok(Map.of("success", false,
                            "message", "This emergency request was cancelled."));
                }

                String rescueName = "Rescue Team";
                if (t.getRescueId() != null) {
                    Optional<RescueTeam> rOpt = rescueRepo.findById(t.getRescueId());
                    if (rOpt.isPresent()) {
                        rescueName = rOpt.get().getFirstName() + " " + rOpt.get().getLastName();
                    }
                }

                Optional<EmergencyApplication> appOpt = emergencyRepo.findById(emergencyId);
                Employee assignedDoctor = null;
                if (appOpt.isPresent()) {
                    String category = appOpt.get().getAnimalCategory();
                    List<Employee> doctors = employeeRepo.findByRoleAndSpecialty("Doctor", category);
                    if (doctors.isEmpty()) {
                        doctors = employeeRepo.findAll().stream()
                                .filter(e -> "Doctor".equalsIgnoreCase(e.getRole()))
                                .collect(Collectors.toList());
                    }
                    if (!doctors.isEmpty()) {
                        assignedDoctor = doctors.get(0);
                        t.setDoctorId(assignedDoctor.getId());
                    }
                }

                t.setStatus("Awaiting Doctor");
                treatmentRepo.save(t);

                if (assignedDoctor != null) {
                    try {
                        String msg = "PetsCare: Rescue completed by " + rescueName +
                                ". Animal is ready for treatment. Emergency App #" + emergencyId;
                        SMSService.sendSMS(assignedDoctor.getPhone(), msg);
                        return ResponseEntity.ok(Map.of("success", true,
                                "message", "Mission completed! Dr. " + assignedDoctor.getFirstName() + " notified."));
                    } catch (Exception smsEx) {
                        logger.warn("Rescue completion SMS failed: {}", smsEx.getMessage());
                    }
                }

                return ResponseEntity.ok(Map.of("success", true,
                        "message", "Mission completed! Doctor will be assigned shortly."));
            }
        } catch (Exception e) {
            logger.error("Error completing rescue {}", emergencyId, e);
        }
        return ResponseEntity.ok(Map.of("success", false, "message", "Error completing mission"));
    }

    @PostMapping("/cancel/{id}")
    public ResponseEntity<?> cancelMission(@PathVariable("id") Integer emergencyId,
                                           @RequestBody(required = false) Map<String, String> payload,
                                           Authentication auth) {
        try {
            if (auth == null || !auth.isAuthenticated()) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("success", false, "message", "Please log in first."));
            }
            boolean admin = isAdmin(auth);
            Optional<RescueTeam> callerRescue = rescueRepo.findByUsername(auth.getName());
            if (!admin && callerRescue.isEmpty()) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("success", false, "message", "Only Rescue Team or Admin can cancel."));
            }

            Optional<EmergencyApplication> appOpt = emergencyRepo.findById(emergencyId);
            if (appOpt.isEmpty()) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Emergency request not found."));
            }
            EmergencyApplication app = appOpt.get();

            Treatment t = treatmentRepo.findByEmergencyAppId(emergencyId).orElseGet(() -> {
                Treatment created = new Treatment();
                created.setEmergencyAppId(emergencyId);
                created.setRescueId(app.getAssignedRescueId());
                return created;
            });

            if (!admin && callerRescue.isPresent() && t.getRescueId() != null
                    && !callerRescue.get().getId().equals(t.getRescueId())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("success", false, "message", "This request is assigned to another rescue member."));
            }

            String currentStatus = t.getStatus() != null ? t.getStatus() : "Rescue Assigned";
            if (!EmergencyController.isCancellableStatus(currentStatus)) {
                return ResponseEntity.ok(Map.of("success", false,
                        "message", "Cannot cancel mission with status \"" + currentStatus + "\"."));
            }

            String reason = payload != null && payload.get("reason") != null
                    ? InputValidator.sanitizeSingleLine(payload.get("reason"), 500) : "";
            String cancelNote = reason.isEmpty() ? "Cancelled by Rescue Team" : "Cancelled by Rescue Team: " + reason;
            String existingNotes = t.getNotes() != null ? t.getNotes().trim() : "";
            t.setStatus("Cancelled");
            t.setNotes(existingNotes.isEmpty() ? cancelNote : existingNotes + " | " + cancelNote);
            treatmentRepo.save(t);

            if (app.getPhone() != null && !app.getPhone().isBlank()) {
                try {
                    SMSService.sendSMS(app.getPhone(),
                            "PetsCare Notice: Emergency request #" + emergencyId
                                    + " (" + app.getAnimalCategory() + ") has been cancelled by Rescue Team.");
                } catch (Exception smsEx) {
                    logger.warn("Cancel SMS skip: {}", smsEx.getMessage());
                }
            }

            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "Emergency request #" + emergencyId + " has been cancelled."));
        } catch (Exception e) {
            logger.error("Error cancelling mission {}", emergencyId, e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Error cancelling mission."));
        }
    }
}
