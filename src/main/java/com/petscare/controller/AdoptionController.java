package com.petscare.controller;

import com.petscare.entity.AdoptionPet;
import com.petscare.entity.AdoptionRequest;
import com.petscare.repository.AdoptionPetRepository;
import com.petscare.repository.AdoptionRequestRepository;
import com.petscare.security.InputValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/adoption")
public class AdoptionController {

    private static final Logger logger = LoggerFactory.getLogger(AdoptionController.class);

    @Autowired
    private AdoptionPetRepository adoptionPetRepository;

    @Autowired
    private AdoptionRequestRepository adoptionRequestRepository;

    @GetMapping("/list")
    public List<Map<String, Object>> getAdoptionList() {
        return adoptionPetRepository.findAllByOrderByIdDesc()
                .stream()
                .filter(pet -> "Available".equalsIgnoreCase(pet.getStatus()))
                .map(pet -> Map.of(
                        "id", (Object) pet.getId(),
                        "name", pet.getName(),
                        "category", pet.getCategory(),
                        "desc", pet.getDescription() != null ? pet.getDescription() : "",
                        "status", pet.getStatus(),
                        "image", pet.getImageBase64() != null ? pet.getImageBase64() : ""))
                .toList();
    }

    @GetMapping("/pet/{id}/image")
    public ResponseEntity<?> getPetImage(@PathVariable Integer id) {
        var pet = adoptionPetRepository.findById(id).orElse(null);
        if (pet != null && pet.getImageBase64() != null) {
            return ResponseEntity.ok(Map.of("image", pet.getImageBase64()));
        }
        return ResponseEntity.ok(Map.of("image", ""));
    }

    @PostMapping("/request")
    public ResponseEntity<?> requestAdoption(@RequestBody Map<String, String> payload) {
        try {
            Integer petId = Integer.parseInt(payload.get("petId"));
            AdoptionPet pet = adoptionPetRepository.findById(petId).orElse(null);
            if (pet == null || !"Available".equalsIgnoreCase(pet.getStatus())) {
                return ResponseEntity.ok(Map.of("success", false, "message", "This pet is no longer available for adoption."));
            }

            String applicantName = InputValidator.sanitizeSingleLine(payload.get("name"), 150);
            String phone = InputValidator.sanitizeSingleLine(payload.get("phone"), 20);
            String email = payload.get("email") != null ? payload.get("email").trim() : "";
            String reason = InputValidator.sanitizeText(payload.get("reason"), 2000);

            if (applicantName.isEmpty() || !InputValidator.isValidPhone(phone) || reason.isEmpty()) {
                return ResponseEntity.ok(Map.of("success", false,
                        "message", "Name, valid phone number, and reason are required."));
            }
            if (!InputValidator.isValidOptionalEmail(email)) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Invalid email format."));
            }

            AdoptionRequest request = new AdoptionRequest();
            request.setPetId(petId);
            request.setApplicantName(applicantName);
            request.setPhone(phone);
            request.setEmail(email.isEmpty() ? null : email);
            request.setReason(reason);
            request.setStatus("Pending");

            adoptionRequestRepository.save(request);

            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            logger.error("Failed to submit adoption request", e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Could not submit adoption request."));
        }
    }
}
