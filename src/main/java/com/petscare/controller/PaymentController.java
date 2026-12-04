package com.petscare.controller;

import com.petscare.entity.Order;
import com.petscare.entity.PaymentConfig;
import com.petscare.repository.OrderRepository;
import com.petscare.repository.PaymentConfigRepository;
import com.petscare.security.InputValidator;
import com.petscare.service.SSLCommerzService;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/payment")
public class PaymentController {

    private static final Logger logger = LoggerFactory.getLogger(PaymentController.class);

    @Autowired
    private SSLCommerzService sslCommerzService;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private PaymentConfigRepository paymentConfigRepository;

    @RequestMapping(value = "/success", method = { RequestMethod.GET, RequestMethod.POST })
    public void paymentSuccess(@RequestParam Map<String, String> requestParams, HttpServletResponse response) {
        try {
            String tranId = requestParams.get("tran_id");
            String valId = requestParams.get("val_id");

            if (tranId == null || tranId.isBlank() || valId == null || valId.isBlank()) {
                logger.warn("Payment success callback missing tran_id or val_id");
                response.sendRedirect("/shop.html?error=MissingParameters");
                return;
            }

            Order order = orderRepository.findByTransactionId(tranId).orElse(null);
            if (order == null) {
                logger.warn("Order not found for transaction {}", tranId);
                response.sendRedirect("/shop.html?error=OrderNotFound");
                return;
            }

            if ("Paid".equalsIgnoreCase(order.getPaymentStatus())) {
                response.sendRedirect("/thank_you.html?type=order");
                return;
            }

            boolean valid = sslCommerzService.validatePayment(valId, tranId, order.getTotalAmount());
            if (!valid) {
                logger.warn("Rejected unverified payment callback for order {}", order.getId());
                response.sendRedirect("/shop.html?error=PaymentValidationFailed");
                return;
            }

            order.setPaymentStatus("Paid");
            order.setStatus("Paid");
            orderRepository.save(order);
            response.sendRedirect("/thank_you.html?type=order");
        } catch (Exception e) {
            logger.error("Error in payment success handler", e);
            try {
                response.sendRedirect("/shop.html?error=SystemError");
            } catch (Exception ex) {
                logger.error("Redirect failed", ex);
            }
        }
    }

    @RequestMapping(value = "/fail", method = { RequestMethod.GET, RequestMethod.POST })
    public void paymentFail(@RequestParam Map<String, String> requestParams, HttpServletResponse response)
            throws Exception {
        String tranId = requestParams.get("tran_id");
        if (tranId != null && !tranId.isBlank()) {
            orderRepository.findByTransactionId(tranId).ifPresent(order -> {
                if ("Pending".equalsIgnoreCase(order.getPaymentStatus())) {
                    order.setPaymentStatus("Failed");
                    orderRepository.save(order);
                }
            });
        }
        response.sendRedirect("/shop.html?error=PaymentFailed");
    }

    @RequestMapping(value = "/cancel", method = { RequestMethod.GET, RequestMethod.POST })
    public void paymentCancel(@RequestParam Map<String, String> requestParams, HttpServletResponse response)
            throws Exception {
        String tranId = requestParams.get("tran_id");
        if (tranId != null && !tranId.isBlank()) {
            orderRepository.findByTransactionId(tranId).ifPresent(order -> {
                if ("Pending".equalsIgnoreCase(order.getPaymentStatus())) {
                    order.setPaymentStatus("Cancelled");
                    orderRepository.save(order);
                }
            });
        }
        response.sendRedirect("/shop.html?error=PaymentCancelled");
    }

    @GetMapping("/settings")
    public ResponseEntity<Map<String, Object>> getSettings() {
        PaymentConfig cfg = paymentConfigRepository.findAll().stream().findFirst().orElse(new PaymentConfig());
        Map<String, Object> safe = new HashMap<>();
        safe.put("id", cfg.getId());
        safe.put("storeId", cfg.getStoreId() != null ? cfg.getStoreId() : "");
        safe.put("live", cfg.isLive());
        safe.put("hasStorePassword", cfg.getStorePassword() != null && !cfg.getStorePassword().isBlank());
        // Never expose storePassword back over the network
        safe.put("storePassword", "");
        return ResponseEntity.ok(safe);
    }

    @PostMapping("/settings")
    public ResponseEntity<?> updateSettings(@RequestBody Map<String, Object> payload) {
        String storeId = InputValidator.sanitizeSingleLine(
                payload.get("storeId") != null ? String.valueOf(payload.get("storeId")) : "", 120);
        String newStorePassword = payload.get("storePassword") != null
                ? String.valueOf(payload.get("storePassword")).trim()
                : "";
        Object liveObj = payload.containsKey("isLive") ? payload.get("isLive") : payload.get("live");
        boolean isLive = liveObj != null && Boolean.parseBoolean(String.valueOf(liveObj));

        if (storeId.isEmpty()) {
            return ResponseEntity.ok(Map.of("success", false, "message", "Store ID is required."));
        }

        PaymentConfig existing = paymentConfigRepository.findAll().stream().findFirst().orElse(null);
        String effectivePassword = !newStorePassword.isEmpty()
                ? newStorePassword
                : (existing != null ? existing.getStorePassword() : "");
        if (effectivePassword == null || effectivePassword.isBlank()) {
            return ResponseEntity.ok(Map.of("success", false, "message", "Store password is required."));
        }

        PaymentConfig config = existing != null ? existing : new PaymentConfig();
        config.setStoreId(storeId);
        config.setStorePassword(effectivePassword);
        config.setLive(isLive);
        paymentConfigRepository.save(config);
        return ResponseEntity.ok(Map.of("success", true));
    }

    @GetMapping("/test/latest-order")
    public ResponseEntity<?> getLatestOrder() {
        Order latest = orderRepository.findTop5ByOrderByIdDesc().stream().findFirst().orElse(null);
        if (latest == null) {
            return ResponseEntity.ok(Map.of("message", "No orders found"));
        }
        return ResponseEntity.ok(Map.of(
                "id", latest.getId(),
                "customerName", latest.getCustomerName(),
                "transactionId", latest.getTransactionId(),
                "paymentMethod", latest.getPaymentMethod(),
                "paymentStatus", latest.getPaymentStatus(),
                "status", latest.getStatus()));
    }
}
