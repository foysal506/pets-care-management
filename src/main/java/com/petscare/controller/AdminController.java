package com.petscare.controller;

import com.petscare.entity.Order;
import com.petscare.repository.OrderRepository;
import com.petscare.repository.EmployeeRepository;
import com.petscare.repository.RescueTeamRepository;
import com.petscare.repository.TreatmentRepository;
import com.petscare.repository.DonationRepository;
import com.petscare.security.InputValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private static final Logger logger = LoggerFactory.getLogger(AdminController.class);

    @Autowired
    private OrderRepository orderRepo;
    @Autowired
    private com.petscare.repository.CustomerRepository customerRepo;
    @Autowired
    private EmployeeRepository employeeRepo;
    @Autowired
    private RescueTeamRepository rescueRepo;
    @Autowired
    private TreatmentRepository treatmentRepo;
    @Autowired
    private DonationRepository donationRepo;
    @Autowired
    private com.petscare.repository.EmergencyApplicationRepository emergencyRepo;

    @GetMapping("/orders")
    public List<Order> getOrders() {
        return orderRepo.findAllByOrderByIdDesc();
    }

    @GetMapping("/stats")
    public Map<String, Object> getStats() {
        Double totalDonation = donationRepo.sumSuccessfulDonations();
        return Map.of(
                "users", customerRepo.count(),
                "doctors", employeeRepo.countDoctors(),
                "rescuers", rescueRepo.count(),
                "recovered", treatmentRepo.countCompleted(),
                "donations", totalDonation != null ? totalDonation : 0.0,
                "orders", orderRepo.count(),
                "emergencies", emergencyRepo.count());
    }

    @GetMapping("/dashboard-summary")
    public Map<String, Object> getDashboardSummary() {
        return Map.of(
                "stats", getStats(),
                "recentOrders", orderRepo.findTop5ByOrderByIdDesc());
    }

    @PostMapping("/update_order")
    public ResponseEntity<?> updateOrder(@RequestBody Map<String, String> payload) {
        try {
            Integer id = Integer.parseInt(payload.get("orderId"));
            String status = payload.get("status");
            String phone = payload.get("phone");

            if (status == null || !InputValidator.ALLOWED_ORDER_STATUSES.contains(status)) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Invalid order status."));
            }

            Optional<Order> orderOpt = orderRepo.findById(id);
            if (orderOpt.isPresent()) {
                Order order = orderOpt.get();
                order.setStatus(status);
                orderRepo.save(order);

                if (phone != null && !phone.isEmpty()) {
                    try {
                        String message = getSMSMessage(status, order);
                        com.petscare.utils.SMSService.sendSMS(phone, message);
                    } catch (Exception smsEx) {
                        logger.warn("Failed to send order SMS: {}", smsEx.getMessage());
                    }
                }

                return ResponseEntity.ok(Map.of("success", true));
            }
        } catch (Exception e) {
            logger.error("Failed to update order", e);
        }
        return ResponseEntity.ok(Map.of("success", false, "message", "Could not update order."));
    }

    private String getSMSMessage(String status, Order order) {
        String orderId = "#" + order.getId();
        switch (status) {
            case "Approved":
                return "PetsCare: Your order " + orderId
                        + " has been APPROVED! We're preparing your items for delivery. Total: ৳"
                        + order.getTotalAmount() + ". Thank you!";
            case "Rejected":
                return "PetsCare: We regret to inform you that your order " + orderId
                        + " has been declined. Please contact us for more information.";
            case "Delivered":
                return "PetsCare: Your order " + orderId
                        + " has been DELIVERED! Thank you for shopping with us. We hope you enjoy your purchase!";
            default:
                return "PetsCare: Your order " + orderId + " status has been updated to: " + status;
        }
    }

    @PostMapping("/orders/{id}/approve")
    public ResponseEntity<?> approveOrder(@PathVariable Integer id) {
        try {
            Optional<Order> orderOpt = orderRepo.findById(id);
            if (orderOpt.isPresent()) {
                Order order = orderOpt.get();
                order.setStatus("Out for Delivery");
                orderRepo.save(order);

                if (order.getPhone() != null && !order.getPhone().isEmpty()) {
                    try {
                        String message = "PetsCare: Your order #" + order.getId() +
                                " is packed and out for delivery. Total: ৳" + order.getTotalAmount() +
                                ". Thank you!";
                        com.petscare.utils.SMSService.sendSMS(order.getPhone(), message);
                    } catch (Exception smsEx) {
                        logger.warn("Failed to send order approval SMS: {}", smsEx.getMessage());
                    }
                }

                return ResponseEntity.ok(Map.of("success", true, "message", "Order approved and SMS sent"));
            }
            return ResponseEntity.ok(Map.of("success", false, "message", "Order not found"));
        } catch (Exception e) {
            logger.error("Failed to approve order {}", id, e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Could not approve order."));
        }
    }

    @PostMapping("/orders/{id}/reject")
    public ResponseEntity<?> rejectOrder(@PathVariable Integer id) {
        try {
            Optional<Order> orderOpt = orderRepo.findById(id);
            if (orderOpt.isPresent()) {
                Order order = orderOpt.get();
                order.setStatus("Rejected");
                orderRepo.save(order);

                if (order.getPhone() != null && !order.getPhone().isEmpty()) {
                    try {
                        String message = "PetsCare: Your order #" + order.getId() +
                                " has been declined. Please contact us for more information.";
                        com.petscare.utils.SMSService.sendSMS(order.getPhone(), message);
                    } catch (Exception smsEx) {
                        logger.warn("Failed to send order rejection SMS: {}", smsEx.getMessage());
                    }
                }

                return ResponseEntity.ok(Map.of("success", true, "message", "Order rejected and SMS sent"));
            }
            return ResponseEntity.ok(Map.of("success", false, "message", "Order not found"));
        } catch (Exception e) {
            logger.error("Failed to reject order {}", id, e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Could not reject order."));
        }
    }
}
