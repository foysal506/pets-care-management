package com.petscare.controller;

import com.petscare.entity.Employee;
import com.petscare.entity.RescueTeam;
import com.petscare.repository.AdoptionPetRepository;
import com.petscare.repository.AdoptionRequestRepository;
import com.petscare.repository.EmployeeRepository;
import com.petscare.repository.RescueTeamRepository;
import com.petscare.utils.SMSService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminUserController {

    @Autowired
    private EmployeeRepository employeeRepo;
    @Autowired
    private RescueTeamRepository rescueRepo;
    @Autowired
    private com.petscare.repository.EmergencyApplicationRepository emergencyRepo;
    @Autowired
    private com.petscare.repository.ProductRepository productRepo;
    @Autowired
    private com.petscare.repository.TreatmentRepository treatmentRepo;
    @Autowired
    private com.petscare.repository.AdoptionRequestRepository adoptionRequestRepo;
    @Autowired
    private com.petscare.repository.AdoptionPetRepository adoptionPetRepo;

    // Doctor Management
    @GetMapping("/doctor")
    public List<Map<String, Object>> listDoctors() {
        return employeeRepo.findByRoleIgnoreCaseOrderByIdDesc("Doctor").stream()
                .map(d -> {
                    Map<String, Object> m = new java.util.HashMap<>();
                    m.put("id", d.getId());
                    m.put("firstName", d.getFirstName() != null ? d.getFirstName() : "");
                    m.put("lastName", d.getLastName() != null ? d.getLastName() : "");
                    m.put("specialty", d.getSpecialty() != null ? d.getSpecialty() : "General");
                    m.put("phone", d.getPhone() != null ? d.getPhone() : "");
                    m.put("location", d.getLocation() != null ? d.getLocation() : "");
                    m.put("photo", d.getPhoto() != null ? d.getPhoto() : "");
                    m.put("role", d.getRole() != null ? d.getRole() : "Doctor");
                    return m;
                })
                .toList();
    }

    @PostMapping("/doctor")
    public ResponseEntity<?> addDoctor(@RequestBody Map<String, String> payload) {
        try {
            Employee doc = new Employee();

            String fullName = payload.get("name");
            if (fullName != null) {
                String[] parts = fullName.split(" ", 2);
                doc.setFirstName(parts[0]);
                doc.setLastName(parts.length > 1 ? parts[1] : "");
            } else {
                doc.setFirstName(payload.get("fname"));
                doc.setLastName(payload.get("lname"));
            }

            doc.setUsername(payload.get("username"));
            doc.setPassword(payload.get("password"));
            doc.setSpecialty(payload.get("specialty"));
            doc.setPhone(payload.get("phone"));
            doc.setLocation(payload.get("location"));
            doc.setPhoto(payload.get("photo"));
            doc.setAge(30); // Default
            doc.setGender("M"); // Default
            doc.setSalary(5000); // Default
            doc.setWorkingHours(8); // Default
            doc.setAdminId(1); // Default
            doc.setRole("Doctor");

            employeeRepo.save(doc);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            e.printStackTrace();
            String msg = e.getMessage() != null ? e.getMessage() : "Unknown error occurred";
            return ResponseEntity.ok(Map.of("success", false, "message", msg));
        }
    }

    @PostMapping("/delete_doctor")
    public ResponseEntity<?> deleteDoctor(@RequestBody Map<String, String> payload) {
        try {
            Integer id = Integer.parseInt(payload.get("id"));

            // Unassign from treatments first
            List<com.petscare.entity.Treatment> treatments = treatmentRepo.findByDoctorId(id);

            for (com.petscare.entity.Treatment t : treatments) {
                t.setDoctorId(null);
                // Optionally set status back to 'New' or keep as is?
                // Keeping as is or maybe 'Doctor Unassigned' - but 'null' doctor usually
                // implies 'New' or 'RescueRequested' state depending on flow.
                // For safety and minimal side effect, we just nullify the doctor.
                treatmentRepo.save(t);
            }

            employeeRepo.deleteById(id);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            return ResponseEntity.ok(Map.of("success", false, "message", e.getMessage()));
        }
    }

    // Rescue Management
    @GetMapping("/rescue_list")
    public List<Map<String, Object>> listRescue() {
        return rescueRepo.findAllByOrderByIdDesc().stream()
                .map(r -> {
                    Map<String, Object> m = new java.util.HashMap<>();
                    m.put("id", r.getId());
                    m.put("firstName", r.getFirstName() != null ? r.getFirstName() : "");
                    m.put("lastName", r.getLastName() != null ? r.getLastName() : "");
                    m.put("phone", r.getPhone() != null ? r.getPhone() : "");
                    m.put("location", r.getLocation() != null ? r.getLocation() : "");
                    m.put("photo", r.getPhoto() != null ? r.getPhoto() : "");
                    m.put("status", r.getStatus() != null ? r.getStatus() : "Active");
                    return m;
                })
                .toList();
    }

    @PostMapping("/add_rescue")
    public ResponseEntity<?> addRescue(@RequestBody Map<String, String> payload) {
        try {
            RescueTeam rescue = new RescueTeam();

            if (payload.containsKey("name")) {
                String fullName = payload.get("name");
                String[] parts = fullName.split(" ", 2);
                rescue.setFirstName(parts[0]);
                rescue.setLastName(parts.length > 1 ? parts[1] : "");
            } else {
                rescue.setFirstName(payload.get("firstName"));
                rescue.setLastName(payload.get("lastName"));
            }

            rescue.setPhone(payload.get("phone"));
            rescue.setLocation(payload.get("location"));
            rescue.setPhoto(payload.get("photo"));
            rescue.setUsername(payload.get("username"));
            rescue.setPassword(payload.get("password"));
            rescue.setStatus("Available");

            rescueRepo.save(rescue);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            e.printStackTrace();
            String msg = e.getMessage() != null ? e.getMessage() : "Unknown error occurred";
            return ResponseEntity.ok(Map.of("success", false, "message", msg));
        }
    }

    @PostMapping("/delete_rescue")
    public ResponseEntity<?> deleteRescue(@RequestBody Map<String, String> payload) {
        try {
            Integer id = Integer.parseInt(payload.get("id"));

            // Unassign from emergency applications first
            var apps = emergencyRepo.findAll().stream()
                    .filter(app -> id.equals(app.getAssignedRescueId()))
                    .toList();

            for (var app : apps) {
                app.setAssignedRescueId(null);
                emergencyRepo.save(app);
            }

            // Unassign from treatments
            var treatments = treatmentRepo.findAll().stream()
                    .filter(t -> id.equals(t.getRescueId()))
                    .toList();

            for (var t : treatments) {
                t.setRescueId(null);
                treatmentRepo.save(t);
            }

            rescueRepo.deleteById(id);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            e.printStackTrace();
            String msg = e.getMessage() != null ? e.getMessage() : "Unknown error occurred";
            return ResponseEntity.ok(Map.of("success", false, "message", msg));
        }
    }

    // Shop Management
    @PostMapping("/add_product")
    public ResponseEntity<?> addProduct(@RequestBody Map<String, Object> payload) {
        try {
            com.petscare.entity.Product p = new com.petscare.entity.Product();
            p.setName((String) payload.get("name"));
            p.setCategory((String) payload.get("category"));
            p.setDescription((String) payload.get("description"));
            p.setPrice(Double.parseDouble(payload.get("price").toString()));
            p.setQuantity(Integer.parseInt(payload.get("quantity").toString()));
            p.setImageBase64((String) payload.get("image"));
            productRepo.save(p);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.ok(Map.of("success", false, "message", e.getMessage()));
        }
    }

    @PostMapping("/delete_product")
    public ResponseEntity<?> deleteProduct(@RequestBody Map<String, String> payload) {
        try {
            Integer id = Integer.parseInt(payload.get("id"));
            productRepo.deleteById(id);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            return ResponseEntity.ok(Map.of("success", false, "message", e.getMessage()));
        }
    }

    // Treatment Management
    @GetMapping("/treatments/list")
    public List<Map<String, Object>> listTreatments() {
        var treatments = treatmentRepo.findAllByOrderByIdDesc();
        if (treatments.isEmpty()) {
            return List.of();
        }

        List<Integer> appIds = treatments.stream()
                .map(com.petscare.entity.Treatment::getEmergencyAppId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();

        List<Integer> docIds = treatments.stream()
                .map(com.petscare.entity.Treatment::getDoctorId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();

        Map<Integer, com.petscare.repository.EmergencyApplicationRepository.EmergencySummary> appMap =
                appIds.isEmpty() ? Map.of() : emergencyRepo.findSummariesByIds(appIds).stream()
                        .collect(java.util.stream.Collectors.toMap(
                                com.petscare.repository.EmergencyApplicationRepository.EmergencySummary::getId,
                                java.util.function.Function.identity(),
                                (a, b) -> a));

        Map<Integer, Employee> docMap = docIds.isEmpty() ? Map.of() : employeeRepo.findAllById(docIds).stream()
                .collect(java.util.stream.Collectors.toMap(
                        Employee::getId,
                        java.util.function.Function.identity(),
                        (a, b) -> a));

        return treatments.stream().map(t -> {
            var app = t.getEmergencyAppId() != null ? appMap.get(t.getEmergencyAppId()) : null;
            String applicant = app != null && app.getApplicantName() != null ? app.getApplicantName() : "Unknown";
            String animal = app != null && app.getAnimalCategory() != null ? app.getAnimalCategory() : "Unknown";

            String doctorName = "Unassigned";
            if (t.getDoctorId() != null) {
                var doc = docMap.get(t.getDoctorId());
                if (doc != null) {
                    doctorName = doc.getFirstName() + " " + doc.getLastName();
                }
            }

            Map<String, Object> item = new java.util.HashMap<>();
            item.put("id", t.getId());
            item.put("appId", t.getEmergencyAppId());
            item.put("applicant", applicant);
            item.put("animal", animal);
            item.put("doctor", doctorName);
            item.put("status", t.getStatus() != null ? t.getStatus() : "Pending");
            item.put("updated", t.getLastUpdated() != null ? t.getLastUpdated().toString() : "N/A");
            return item;
        }).toList();
    }

    // Adoption Management
    @GetMapping("/adoption/requests")
    public List<Map<String, Object>> listAdoptionRequests() {
        var requests = adoptionRequestRepo.findAllByOrderByIdDesc();
        if (requests.isEmpty()) {
            return List.of();
        }

        List<Integer> petIds = requests.stream()
                .map(com.petscare.entity.AdoptionRequest::getPetId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();

        Map<Integer, String> petNames = petIds.isEmpty() ? Map.of() : adoptionPetRepo.findNamesByIds(petIds).stream()
                .collect(java.util.stream.Collectors.toMap(
                        AdoptionPetRepository.PetNameProjection::getId,
                        p -> p.getName() != null ? p.getName() : "Unknown Pet",
                        (a, b) -> a));

        return requests.stream().map(r -> {
            Map<String, Object> item = new java.util.HashMap<>();
            item.put("id", r.getId());
            item.put("petName", r.getPetId() != null ? petNames.getOrDefault(r.getPetId(), "Unknown Pet") : "Unknown Pet");
            item.put("applicant", r.getApplicantName() != null ? r.getApplicantName() : "");
            item.put("phone", r.getPhone() != null ? r.getPhone() : "");
            item.put("reason", r.getReason() != null ? r.getReason() : "");
            item.put("status", r.getStatus() != null ? r.getStatus() : "Pending");
            return item;
        }).toList();
    }

    @GetMapping("/adoption/pets")
    public List<AdoptionPetRepository.AdoptionPetSummary> listAdoptionPets() {
        return adoptionPetRepo.findAllSummariesOrderByIdDesc();
    }

    @PostMapping("/adoption/decide")
    public ResponseEntity<?> decideAdoption(@RequestBody Map<String, String> payload) {
        try {
            Integer id = Integer.parseInt(payload.get("requestId"));
            String status = payload.get("status");
            var req = adoptionRequestRepo.findById(id).orElseThrow();
            req.setStatus(status);
            adoptionRequestRepo.save(req);

            // If approved, mark pet as adopted
            if ("Approved".equalsIgnoreCase(status)) {
                var pet = adoptionPetRepo.findById(req.getPetId()).orElse(null);
                if (pet != null) {
                    pet.setStatus("Adopted");
                    adoptionPetRepo.save(pet);

                    // Send SMS notification to applicant
                    try {
                        String msg = "PetsCare: Congratulations! Your adoption request for " + pet.getName() +
                                " has been APPROVED. Please contact us to complete the adoption process. Thank you!";
                        SMSService.sendSMS(req.getPhone(), msg);
                        System.out.println("✓ Sent adoption approval SMS to: " + req.getPhone());
                    } catch (Exception smsEx) {
                        System.err.println("Failed to send adoption approval SMS: " + smsEx.getMessage());
                    }
                }
            } else if ("Rejected".equalsIgnoreCase(status)) {
                // Send SMS notification for rejection
                try {
                    var pet = adoptionPetRepo.findById(req.getPetId()).orElse(null);
                    String petName = (pet != null) ? pet.getName() : "the pet";
                    String msg = "PetsCare: We regret to inform you that your adoption request for " + petName +
                            " has been declined. Please contact us for more information.";
                    SMSService.sendSMS(req.getPhone(), msg);
                    System.out.println("✓ Sent adoption rejection SMS to: " + req.getPhone());
                } catch (Exception smsEx) {
                    System.err.println("Failed to send adoption rejection SMS: " + smsEx.getMessage());
                }
            }

            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            return ResponseEntity.ok(Map.of("success", false, "message", e.getMessage()));
        }
    }

    @PostMapping("/adoption/move")
    public ResponseEntity<?> moveToAdoption(@RequestBody Map<String, String> payload) {
        try {
            Integer treatmentId = Integer.parseInt(payload.get("treatmentId"));
            var treatment = treatmentRepo.findById(treatmentId).orElseThrow();

            // Create Adoption Pet
            var app = emergencyRepo.findById(treatment.getEmergencyAppId()).orElseThrow();

            com.petscare.entity.AdoptionPet pet = new com.petscare.entity.AdoptionPet();
            pet.setName(app.getAnimalCategory()); // Or some name
            pet.setCategory(app.getAnimalCategory());
            // pet.setAge(0); // Field doesn't exist
            pet.setDescription("Recovered from: " + app.getDescription());
            pet.setImageBase64(app.getImageBase64());
            pet.setStatus("Available");
            // pet.setPrice(0.0); // Field doesn't exist

            adoptionPetRepo.save(pet);

            treatment.setStatus("Moved to Adoption");
            treatmentRepo.save(treatment);

            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            return ResponseEntity.ok(Map.of("success", false, "message", e.getMessage()));
        }
    }

    // Emergency Applications Management (lightweight summary; loads photo on demand)
    @GetMapping("/applications")
    public List<com.petscare.repository.EmergencyApplicationRepository.EmergencySummary> listApplications() {
        return emergencyRepo.findAllSummariesOrderByIdDesc();
    }

    @GetMapping("/applications/{id}/image")
    public ResponseEntity<?> getApplicationImage(@PathVariable("id") Integer id) {
        return emergencyRepo.findById(id)
                .map(app -> ResponseEntity.ok(Map.of("image", app.getImageBase64() != null ? app.getImageBase64() : "")))
                .orElseGet(() -> ResponseEntity.ok(Map.of("image", "")));
    }

    @PostMapping("/modify_password")
    public ResponseEntity<?> modifyUserPassword(@RequestBody Map<String, String> payload) {
        try {
            String role = payload.getOrDefault("role", "").trim().toLowerCase();
            Integer id = Integer.parseInt(payload.get("id"));
            String newPassword = payload.getOrDefault("newPassword", "");

            if (newPassword.length() < 4) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Password must be at least 4 characters."));
            }

            if ("doctor".equals(role) || "employee".equals(role)) {
                var docOpt = employeeRepo.findById(id);
                if (docOpt.isPresent()) {
                    Employee doc = docOpt.get();
                    doc.setPassword(newPassword);
                    employeeRepo.save(doc);
                    return ResponseEntity.ok(Map.of("success", true, "message", "Doctor password updated."));
                }
            } else if ("rescue".equals(role)) {
                var rOpt = rescueRepo.findById(id);
                if (rOpt.isPresent()) {
                    RescueTeam r = rOpt.get();
                    r.setPassword(newPassword);
                    rescueRepo.save(r);
                    return ResponseEntity.ok(Map.of("success", true, "message", "Rescue member password updated."));
                }
            }
            return ResponseEntity.ok(Map.of("success", false, "message", "User not found."));
        } catch (Exception e) {
            return ResponseEntity.ok(Map.of("success", false, "message", e.getMessage()));
        }
    }
}
