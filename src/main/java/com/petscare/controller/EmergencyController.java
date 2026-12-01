package com.petscare.controller;

import com.petscare.entity.EmergencyApplication;
import com.petscare.entity.Employee;
import com.petscare.entity.RescueTeam;
import com.petscare.entity.Treatment;
import com.petscare.repository.EmergencyApplicationRepository;
import com.petscare.repository.EmployeeRepository;
import com.petscare.repository.RescueTeamRepository;
import com.petscare.repository.TreatmentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/emergency")
public class EmergencyController {

    @Autowired
    private EmergencyApplicationRepository emergencyRepo;
    @Autowired
    private RescueTeamRepository rescueRepo;
    @Autowired
    private TreatmentRepository treatmentRepo;
    @Autowired
    private EmployeeRepository employeeRepo;

    @PostMapping("/submit")
    public ResponseEntity<?> submitEmergency(@RequestBody Map<String, String> payload) {
        try {
            String area = payload.get("area");
            String category = payload.get("animalCategory");

            // 1. Find Rescue Team
            // First try same area with "Active" status
            List<RescueTeam> rescues = rescueRepo.findByLocationContainingIgnoreCaseAndStatus(area, "Active");
            // Then try "Off Duty" in same area
            if (rescues.isEmpty()) {
                rescues = rescueRepo.findByLocationContainingIgnoreCaseAndStatus(area, "Off Duty");
            }
            // Fallback: any Active or Off Duty rescue from anywhere
            if (rescues.isEmpty()) {
                rescues = rescueRepo.findAll().stream()
                        .filter(r -> "Active".equalsIgnoreCase(r.getStatus())
                                || "Off Duty".equalsIgnoreCase(r.getStatus()))
                        .collect(Collectors.toList());
            }
            RescueTeam assignedRescue = rescues.isEmpty() ? null : rescues.get(0);

            // 2. Save Application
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

            // STEP 1: Only assign Rescue Team now; Doctor is assigned AFTER rescue completes.

            // 5. Build response with full assignment details
            String rescueName = assignedRescue != null
                    ? assignedRescue.getFirstName() + " " + assignedRescue.getLastName()
                    : "No rescue available";
            String rescuePhone = assignedRescue != null ? assignedRescue.getPhone() : "-";
            String rescueLocation = assignedRescue != null ? assignedRescue.getLocation() : "-";
            String rescueStatus = assignedRescue != null ? assignedRescue.getStatus() : "-";

            String doctorName = "Assigned after Rescue Team marks as Rescued";
            String doctorSpecialty = "Based on pet condition";
            String doctorPhone = "-";

            Map<String, Object> responseMap = new HashMap<>();
            responseMap.put("success", true);
            responseMap.put("message", "Emergency application submitted successfully! App ID: #" + app.getId());
            responseMap.put("id", app.getId());
            responseMap.put("category", category);
            // Rescue assignment info
            responseMap.put("assignedRescueName", rescueName);
            responseMap.put("assignedRescuePhone", rescuePhone);
            responseMap.put("assignedRescueLocation", rescueLocation);
            responseMap.put("assignedRescueStatus", rescueStatus);
            // Doctor assignment info
            responseMap.put("assignedDoctorName", doctorName);
            responseMap.put("assignedDoctorSpecialty", doctorSpecialty);
            responseMap.put("assignedDoctorPhone", doctorPhone);

            return ResponseEntity.ok(responseMap);

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.ok(Map.of("success", false, "message", e.getMessage()));
        }
    }
}
