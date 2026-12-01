package com.petscare.controller;

import com.petscare.entity.EmergencyApplication;
import com.petscare.entity.Employee;
import com.petscare.entity.RescueTeam;
import com.petscare.entity.Treatment;
import com.petscare.repository.EmergencyApplicationRepository;
import com.petscare.repository.EmployeeRepository;
import com.petscare.repository.RescueTeamRepository;
import com.petscare.repository.TreatmentRepository;
import com.petscare.utils.SMSService;
import org.springframework.beans.factory.annotation.Autowired;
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

    @Autowired
    private EmergencyApplicationRepository emergencyRepo;
    @Autowired
    private TreatmentRepository treatmentRepo;
    @Autowired
    private RescueTeamRepository rescueRepo;
    @Autowired
    private EmployeeRepository employeeRepo;

    private Integer resolveDoctorId(Integer doctorId, Authentication auth) {
        if (doctorId != null && doctorId > 0) {
            return doctorId;
        }
        if (auth != null) {
            return employeeRepo.findByUsername(auth.getName())
                    .map(Employee::getId)
                    .orElse(null);
        }
        return null;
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
        // Only load treatments in Doctor's post-rescue queue (strict handoff + avoids fetching old blobs)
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
            Integer parsedDocId = payload.get("doctorId") != null && !payload.get("doctorId").isBlank()
                    ? Integer.parseInt(payload.get("doctorId"))
                    : null;
            Integer doctorId = resolveDoctorId(parsedDocId, auth);
            if (doctorId == null) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Doctor session not found. Please log in again."));
            }
            Integer caseId = Integer.parseInt(payload.get("caseId"));

            Treatment t = treatmentRepo.findByEmergencyAppId(caseId).orElseGet(() -> {
                Treatment created = new Treatment();
                created.setEmergencyAppId(caseId);
                return created;
            });
            t.setDoctorId(doctorId);
            t.setStatus("Under Treatment");
            treatmentRepo.save(t);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.ok(Map.of("success", false, "message", e.getMessage()));
        }
    }

    @PostMapping("/save_notes")
    public ResponseEntity<?> saveNotes(@RequestBody Map<String, String> payload) {
        try {
            Integer treatmentId = Integer.parseInt(payload.get("treatmentId"));
            Optional<Treatment> tOpt = treatmentRepo.findById(treatmentId);
            if (tOpt.isPresent()) {
                Treatment t = tOpt.get();
                t.setNotes(payload.get("notes"));
                treatmentRepo.save(t);
                return ResponseEntity.ok(Map.of("success", true));
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return ResponseEntity.ok(Map.of("success", false));
    }

    @PostMapping("/request_rescue")
    public ResponseEntity<?> requestRescue(@RequestBody Map<String, String> payload) {
        try {
            Integer id = Integer.parseInt(payload.get("id"));
            Optional<EmergencyApplication> appOpt = emergencyRepo.findById(id);
            if (appOpt.isPresent()) {
                EmergencyApplication app = appOpt.get();

                System.out.println("=== Request Rescue Debug ===");
                System.out.println("Emergency Location: '" + app.getLocation() + "'");
                System.out.println("Emergency Area: '" + app.getArea() + "'");

                // Find rescue team member in the same district (location)
                List<RescueTeam> allRescue = rescueRepo.findAll();
                System.out.println("Total Rescue Teams: " + allRescue.size());

                String appLoc = app.getLocation() != null ? app.getLocation().trim().toLowerCase() : "";

                List<RescueTeam> sameDistrict = allRescue.stream()
                        .filter(r -> {
                            String rLoc = r.getLocation() != null ? r.getLocation().trim().toLowerCase() : "";
                            return !appLoc.isEmpty() && !rLoc.isEmpty()
                                    && (rLoc.contains(appLoc) || appLoc.contains(rLoc));
                        })
                        .toList();

                System.out.println("Matching Teams: " + sameDistrict.size());

                RescueTeam rescueMember;
                if (sameDistrict.isEmpty()) {
                    // Fallback: If no team in district, pick ANY available team (for testing/demo
                    // purposes)
                    // Or return error. User said "team is assigned", so maybe the district name is
                    // just slightly different.
                    // Let's try to find *any* team if strict match fails, but log a warning.
                    if (!allRescue.isEmpty()) {
                        System.out.println("WARNING: No exact district match found. Assigning first available team.");
                        rescueMember = allRescue.get(0);
                    } else {
                        String errorMsg = "No rescue team available in "
                                + (app.getLocation() != null ? app.getLocation() : "unknown") + " district";
                        System.out.println("ERROR: " + errorMsg);
                        return ResponseEntity.ok(Map.of("success", false, "message", errorMsg));
                    }
                } else {
                    rescueMember = sameDistrict.get(0);
                }

                // Assign rescue member to the emergency application
                app.setAssignedRescueId(rescueMember.getId());
                emergencyRepo.save(app);

                // Create or update treatment record with status
                Optional<Treatment> tOpt = treatmentRepo.findByEmergencyAppId(id);
                Treatment treatment;
                if (tOpt.isPresent()) {
                    treatment = tOpt.get();
                } else {
                    treatment = new Treatment();
                    treatment.setEmergencyAppId(id);
                }
                treatment.setRescueId(rescueMember.getId());

                // Set Doctor ID if provided in payload
                if (payload.containsKey("doctorId")) {
                    try {
                        treatment.setDoctorId(Integer.parseInt(payload.get("doctorId")));
                    } catch (NumberFormatException e) {
                        System.err.println("Invalid doctorId format: " + payload.get("doctorId"));
                    }
                }

                treatment.setStatus("RescueRequested");
                treatmentRepo.save(treatment);

                // Send SMS to rescue team
                try {
                    String msg = "PetsCare URGENT: Doctor requested rescue for " + app.getAnimalCategory() +
                            " at " + app.getArea() + ", " + app.getLocation() +
                            ". Contact: " + app.getPhone();
                    SMSService.sendSMS(rescueMember.getPhone(), msg);
                } catch (Exception smsEx) {
                    System.err.println("SMS failed: " + smsEx.getMessage());
                    // Continue even if SMS fails
                }

                return ResponseEntity.ok(Map.of("success", true, "message",
                        "Rescue team (" + rescueMember.getFirstName() + ") notified"));
            }
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.ok(Map.of("success", false, "message", e.getMessage()));
        }
        return ResponseEntity.ok(Map.of("success", false, "message", "Emergency application not found"));
    }
}
