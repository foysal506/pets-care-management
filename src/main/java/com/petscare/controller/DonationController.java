package com.petscare.controller;

import com.petscare.entity.Donation;
import com.petscare.repository.DonationRepository;
import com.petscare.security.InputValidator;
import com.petscare.service.SSLCommerzService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.view.RedirectView;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/donation")
public class DonationController {

    private static final Logger logger = LoggerFactory.getLogger(DonationController.class);

    @Autowired
    private DonationRepository donationRepo;

    @Autowired
    private SSLCommerzService sslCommerzService;

    @PostMapping("/init")
    public ResponseEntity<?> initDonation(@RequestBody Map<String, String> payload) {
        try {
            String donorName = InputValidator.sanitizeSingleLine(payload.get("name"), 150);
            String phone = InputValidator.sanitizeSingleLine(payload.get("phone"), 20);
            String purpose = InputValidator.sanitizeSingleLine(payload.get("purpose"), 255);
            double amount = Double.parseDouble(payload.getOrDefault("amount", "0"));

            if (donorName.isEmpty() || !InputValidator.isValidPhone(phone)
                    || !Double.isFinite(amount) || amount < 1 || amount > 10_000_000) {
                return ResponseEntity.ok(Map.of("success", false,
                        "message", "Valid donor name, phone number, and donation amount are required."));
            }

            Donation d = new Donation();
            d.setDonorName(donorName);
            d.setPhone(phone);
            d.setAmount(amount);
            d.setPurpose(purpose.isEmpty() ? "Animal Care" : purpose);
            d.setTransactionId("DON_" + UUID.randomUUID());
            d.setStatus("Pending");
            d.setDate(new Date());

            donationRepo.save(d);

            String gatewayUrl = sslCommerzService.initiatePayment(d);
            return ResponseEntity.ok(Map.of("success", true, "url", gatewayUrl));
        } catch (Exception e) {
            logger.error("Failed to initiate donation", e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Could not initiate donation."));
        }
    }

    @RequestMapping(value = "/success", method = { RequestMethod.GET, RequestMethod.POST })
    public RedirectView paymentSuccess(@RequestParam Map<String, String> params) {
        String tranId = params.get("tran_id");
        String valId = params.get("val_id");
        if (tranId == null || tranId.isBlank() || valId == null || valId.isBlank()) {
            return new RedirectView("/index.html?donation=failed");
        }

        Donation d = donationRepo.findByTransactionId(tranId).orElse(null);
        if (d == null) {
            return new RedirectView("/index.html?donation=failed");
        }
        if ("Successful".equalsIgnoreCase(d.getStatus())) {
            return new RedirectView("/thank_you.html?type=donation");
        }

        if (!sslCommerzService.validatePayment(valId, tranId, d.getAmount())) {
            logger.warn("Rejected unverified donation callback for transaction {}", tranId);
            return new RedirectView("/index.html?donation=failed");
        }

        d.setStatus("Successful");
        donationRepo.save(d);

        if (d.getPhone() != null && !d.getPhone().isEmpty()) {
            String msg = "Dear " + d.getDonorName() + ",\nThank you so much for your generous donation of "
                    + d.getAmount()
                    + " BDT to Pets Care! Your support helps us rescue and treat helpless animals. We are forever grateful for your kindness.\n- Pets Care Team";
            com.petscare.utils.SMSService.sendSMS(d.getPhone(), msg);
        }
        return new RedirectView("/thank_you.html?type=donation");
    }

    @GetMapping("/list")
    public List<Donation> listDonations() {
        return donationRepo.findAllByOrderByIdDesc();
    }
}
