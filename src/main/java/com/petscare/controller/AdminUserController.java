package com.petscare.controller;

import com.petscare.entity.Employee;
import com.petscare.entity.RescueTeam;
import com.petscare.repository.AdminRepository;
import com.petscare.repository.AdoptionPetRepository;
import com.petscare.repository.AdoptionRequestRepository;
import com.petscare.repository.CustomerRepository;
import com.petscare.repository.EmployeeRepository;
import com.petscare.repository.RescueTeamRepository;
import com.petscare.security.InputValidator;
import com.petscare.utils.SMSService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminUserController {

    private static final Logger logger = LoggerFactory.getLogger(AdminUserController.class);

    @Autowired
    private EmployeeRepository employeeRepo;
    @Autowired
    private RescueTeamRepository rescueRepo;
    @Autowired
    private AdminRepository adminRepo;
    @Autowired
    private CustomerRepository customerRepo;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private com.petscare.repository.EmergencyApplicationRepository emergencyRepo;
    @Autowired
    private com.petscare.repository.ProductRepository productRepo;
    @Autowired
    private com.petscare.repository.TreatmentRepository treatmentRepo;
    @Autowired
    private AdoptionRequestRepository adoptionRequestRepo;
    @Autowired
    private AdoptionPetRepository adoptionPetRepo;

    private boolean usernameExists(String username) {
        return adminRepo.findByUsername(username).isPresent()
                || employeeRepo.findByUsername(username).isPresent()
                || rescueRepo.findByUsername(username).isPresent()
                || customerRepo.findByUsername(username).isPresent();
    }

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
            String username = payload.get("username") != null ? payload.get("username").trim() : "";
            String password = payload.get("password");
            String photo = payload.get("photo");

            if (!InputValidator.isValidUsername(username)) {
                return ResponseEntity.ok(Map.of("success", false,
                        "message", "Username must be 3-50 valid characters (letters, numbers, '.', '_', '-')."));
            }
            if (usernameExists(username)) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Username already exists."));
            }
            if (!InputValidator.isValidPassword(password)) {
                return ResponseEntity.ok(Map.of("success", false, "message", InputValidator.passwordPolicyMessage()));
            }
            if (!InputValidator.isValidOptionalImage(photo)) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Invalid or oversized photo format."));
            }

            Employee doc = new Employee();
            String fullName = payload.get("name");
            if (fullName != null) {
                String[] parts = InputValidator.sanitizeSingleLine(fullName, 200).split(" ", 2);
                doc.setFirstName(parts[0]);
                doc.setLastName(parts.length > 1 ? parts[1] : "");
            } else {
                doc.setFirstName(InputValidator.sanitizeSingleLine(payload.get("fname"), 100));
                doc.setLastName(InputValidator.sanitizeSingleLine(payload.get("lname"), 100));
            }
            if (doc.getFirstName() == null || doc.getFirstName().isEmpty()) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Doctor name is required."));
            }

            String phone = InputValidator.sanitizeSingleLine(payload.get("phone"), 20);
            if (!phone.isEmpty() && !InputValidator.isValidPhone(phone)) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Invalid phone number format."));
            }

            doc.setUsername(username);
            doc.setPassword(passwordEncoder.encode(password));
            doc.setSpecialty(InputValidator.sanitizeSingleLine(payload.get("specialty"), 100));
            doc.setPhone(phone);
            doc.setLocation(InputValidator.sanitizeSingleLine(payload.get("location"), 255));
            doc.setPhoto(photo != null ? photo.trim() : null);
            doc.setAge(30);
            doc.setGender("M");
            doc.setSalary(5000);
            doc.setWorkingHours(8);
            doc.setAdminId(1);
            doc.setRole("Doctor");
            doc.setPasswordChanged(false);

            employeeRepo.save(doc);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            logger.error("Failed to add doctor", e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Could not add doctor."));
        }
    }

    @PostMapping("/delete_doctor")
    public ResponseEntity<?> deleteDoctor(@RequestBody Map<String, String> payload) {
        try {
            Integer id = Integer.parseInt(payload.get("id"));
            List<com.petscare.entity.Treatment> treatments = treatmentRepo.findByDoctorId(id);

            for (com.petscare.entity.Treatment t : treatments) {
                t.setDoctorId(null);
                treatmentRepo.save(t);
            }

            employeeRepo.deleteById(id);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            logger.error("Failed to delete doctor", e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Could not delete doctor."));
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
            String username = payload.get("username") != null ? payload.get("username").trim() : "";
            String password = payload.get("password");
            String photo = payload.get("photo");

            if (!InputValidator.isValidUsername(username)) {
                return ResponseEntity.ok(Map.of("success", false,
                        "message", "Username must be 3-50 valid characters (letters, numbers, '.', '_', '-')."));
            }
            if (usernameExists(username)) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Username already exists."));
            }
            if (!InputValidator.isValidPassword(password)) {
                return ResponseEntity.ok(Map.of("success", false, "message", InputValidator.passwordPolicyMessage()));
            }
            if (!InputValidator.isValidOptionalImage(photo)) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Invalid or oversized photo format."));
            }

            RescueTeam rescue = new RescueTeam();
            if (payload.containsKey("name")) {
                String fullName = InputValidator.sanitizeSingleLine(payload.get("name"), 200);
                String[] parts = fullName.split(" ", 2);
                rescue.setFirstName(parts[0]);
                rescue.setLastName(parts.length > 1 ? parts[1] : "");
            } else {
                rescue.setFirstName(InputValidator.sanitizeSingleLine(payload.get("firstName"), 100));
                rescue.setLastName(InputValidator.sanitizeSingleLine(payload.get("lastName"), 100));
            }
            if (rescue.getFirstName() == null || rescue.getFirstName().isEmpty()) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Rescue member name is required."));
            }

            String phone = InputValidator.sanitizeSingleLine(payload.get("phone"), 20);
            if (!phone.isEmpty() && !InputValidator.isValidPhone(phone)) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Invalid phone number format."));
            }

            rescue.setPhone(phone);
            rescue.setLocation(InputValidator.sanitizeSingleLine(payload.get("location"), 255));
            rescue.setPhoto(photo != null ? photo.trim() : null);
            rescue.setUsername(username);
            rescue.setPassword(passwordEncoder.encode(password));
            rescue.setStatus("Available");
            rescue.setPasswordChanged(false);

            rescueRepo.save(rescue);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            logger.error("Failed to add rescue member", e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Could not add rescue member."));
        }
    }

    @PostMapping("/delete_rescue")
    public ResponseEntity<?> deleteRescue(@RequestBody Map<String, String> payload) {
        try {
            Integer id = Integer.parseInt(payload.get("id"));

            var apps = emergencyRepo.findAll().stream()
                    .filter(app -> id.equals(app.getAssignedRescueId()))
                    .toList();

            for (var app : apps) {
                app.setAssignedRescueId(null);
                emergencyRepo.save(app);
            }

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
            logger.error("Failed to delete rescue member", e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Could not delete rescue member."));
        }
    }

    // Shop Management
    @PostMapping("/add_product")
    public ResponseEntity<?> addProduct(@RequestBody Map<String, Object> payload) {
        try {
            String name = InputValidator.sanitizeSingleLine(
                    payload.get("name") != null ? String.valueOf(payload.get("name")) : "", 150);
            String category = InputValidator.sanitizeSingleLine(
                    payload.get("category") != null ? String.valueOf(payload.get("category")) : "", 100);
            String description = InputValidator.sanitizeText(
                    payload.get("description") != null ? String.valueOf(payload.get("description")) : "", 2000);
            String image = payload.get("image") != null ? String.valueOf(payload.get("image")) : null;

            double price = Double.parseDouble(String.valueOf(payload.get("price")));
            int quantity = Integer.parseInt(String.valueOf(payload.get("quantity")));

            if (name.isEmpty() || !Double.isFinite(price) || price < 0 || quantity < 0) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Invalid product details, price, or quantity."));
            }
            if (!InputValidator.isValidOptionalImage(image)) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Invalid or oversized product image."));
            }

            com.petscare.entity.Product p = new com.petscare.entity.Product();
            p.setName(name);
            p.setCategory(category);
            p.setDescription(description);
            p.setPrice(price);
            p.setQuantity(quantity);
            p.setImageBase64(image != null ? image.trim() : null);
            productRepo.save(p);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            logger.error("Failed to add product", e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Could not add product."));
        }
    }

    @PostMapping("/delete_product")
    public ResponseEntity<?> deleteProduct(@RequestBody Map<String, String> payload) {
        try {
            Integer id = Integer.parseInt(payload.get("id"));
            productRepo.deleteById(id);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            logger.error("Failed to delete product", e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Could not delete product."));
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
            if (status == null || !InputValidator.ALLOWED_ADOPTION_DECISIONS.contains(status)) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Invalid adoption decision."));
            }
            var req = adoptionRequestRepo.findById(id).orElseThrow();
            req.setStatus(status);
            adoptionRequestRepo.save(req);

            if ("Approved".equalsIgnoreCase(status)) {
                var pet = adoptionPetRepo.findById(req.getPetId()).orElse(null);
                if (pet != null) {
                    pet.setStatus("Adopted");
                    adoptionPetRepo.save(pet);

                    try {
                        String msg = "PetsCare: Congratulations! Your adoption request for " + pet.getName() +
                                " has been APPROVED. Please contact us to complete the adoption process. Thank you!";
                        SMSService.sendSMS(req.getPhone(), msg);
                    } catch (Exception smsEx) {
                        logger.warn("Failed to send adoption approval SMS: {}", smsEx.getMessage());
                    }
                }
            } else if ("Rejected".equalsIgnoreCase(status)) {
                try {
                    var pet = adoptionPetRepo.findById(req.getPetId()).orElse(null);
                    String petName = (pet != null) ? pet.getName() : "the pet";
                    String msg = "PetsCare: We regret to inform you that your adoption request for " + petName +
                            " has been declined. Please contact us for more information.";
                    SMSService.sendSMS(req.getPhone(), msg);
                } catch (Exception smsEx) {
                    logger.warn("Failed to send adoption rejection SMS: {}", smsEx.getMessage());
                }
            }

            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            logger.error("Failed to decide adoption request", e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Could not update adoption request."));
        }
    }

    @PostMapping("/adoption/move")
    public ResponseEntity<?> moveToAdoption(@RequestBody Map<String, String> payload) {
        try {
            Integer treatmentId = Integer.parseInt(payload.get("treatmentId"));
            var treatment = treatmentRepo.findById(treatmentId).orElseThrow();
            var app = emergencyRepo.findById(treatment.getEmergencyAppId()).orElseThrow();

            com.petscare.entity.AdoptionPet pet = new com.petscare.entity.AdoptionPet();
            pet.setName(app.getAnimalCategory());
            pet.setCategory(app.getAnimalCategory());
            pet.setDescription("Recovered from: " + app.getDescription());
            pet.setImageBase64(app.getImageBase64());
            pet.setStatus("Available");

            adoptionPetRepo.save(pet);

            treatment.setStatus("Moved to Adoption");
            treatmentRepo.save(treatment);

            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            logger.error("Failed to move pet to adoption", e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Could not move pet to adoption."));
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
}
