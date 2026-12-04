package com.petscare.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.petscare.entity.Order;
import com.petscare.entity.Product;
import com.petscare.repository.OrderRepository;
import com.petscare.repository.ProductRepository;
import com.petscare.security.InputValidator;
import com.petscare.service.SSLCommerzService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/shop")
public class ShopController {

    private static final Logger logger = LoggerFactory.getLogger(ShopController.class);

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private SSLCommerzService sslCommerzService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @GetMapping("/products")
    public List<Product> getProducts() {
        return productRepository.findAllByOrderByIdDesc();
    }

    @PostMapping("/checkout")
    @Transactional
    public ResponseEntity<?> checkout(@RequestBody Map<String, Object> payload) {
        try {
            String customerName = InputValidator.sanitizeSingleLine(
                    payload.get("name") != null ? String.valueOf(payload.get("name")) : "", 150);
            String phone = InputValidator.sanitizeSingleLine(
                    payload.get("phone") != null ? String.valueOf(payload.get("phone")) : "", 20);
            String location = InputValidator.sanitizeSingleLine(
                    payload.get("location") != null ? String.valueOf(payload.get("location")) : "", 255);
            String paymentMethod = InputValidator.sanitizeSingleLine(
                    payload.get("paymentMethod") != null ? String.valueOf(payload.get("paymentMethod")) : "", 30);

            if (customerName.isEmpty() || !InputValidator.isValidPhone(phone) || location.isEmpty()) {
                return ResponseEntity.ok(Map.of("success", false,
                        "message", "Customer name, valid phone number, and delivery address are required."));
            }
            if (!"COD".equals(paymentMethod) && !"SSLCommerz".equals(paymentMethod)) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Invalid payment method."));
            }

            Object rawItems = payload.get("items");
            if (rawItems == null) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Cart is empty."));
            }

            List<Map<String, Object>> clientItems;
            if (rawItems instanceof String itemsJson) {
                clientItems = objectMapper.readValue(itemsJson, new TypeReference<>() {});
            } else {
                clientItems = objectMapper.convertValue(rawItems, new TypeReference<>() {});
            }

            if (clientItems == null || clientItems.isEmpty() || clientItems.size() > 100) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Invalid cart items."));
            }

            // Recompute total strictly from database prices and validate available stock
            double serverTotal = 0.0;
            List<Map<String, Object>> verifiedItems = new ArrayList<>();
            for (Map<String, Object> item : clientItems) {
                Object idObj = item.get("id");
                Object qtyObj = item.get("quantity");
                if (idObj == null || qtyObj == null) {
                    return ResponseEntity.ok(Map.of("success", false, "message", "Invalid cart item entry."));
                }
                int productId = Integer.parseInt(String.valueOf(idObj));
                int qty = Integer.parseInt(String.valueOf(qtyObj));
                if (qty <= 0 || qty > 1000) {
                    return ResponseEntity.ok(Map.of("success", false, "message", "Invalid item quantity."));
                }

                Product product = productRepository.findById(productId).orElse(null);
                if (product == null) {
                    return ResponseEntity.ok(Map.of("success", false, "message", "One or more products were not found."));
                }
                if (product.getQuantity() == null || product.getQuantity() < qty) {
                    return ResponseEntity.ok(Map.of("success", false,
                            "message", "Insufficient stock for " + product.getName()));
                }

                product.setQuantity(product.getQuantity() - qty);
                productRepository.save(product);

                double unitPrice = product.getPrice() != null ? product.getPrice() : 0.0;
                serverTotal += unitPrice * qty;

                Map<String, Object> snapshot = new LinkedHashMap<>();
                snapshot.put("id", product.getId());
                snapshot.put("name", product.getName());
                snapshot.put("price", unitPrice);
                snapshot.put("quantity", qty);
                verifiedItems.add(snapshot);
            }

            if (serverTotal <= 0) {
                return ResponseEntity.ok(Map.of("success", false, "message", "Order total must be greater than zero."));
            }

            Order order = new Order();
            order.setCustomerName(customerName);
            order.setPhone(phone);
            order.setLocation(location);
            order.setItems(objectMapper.writeValueAsString(verifiedItems));
            order.setPaymentMethod(paymentMethod);
            order.setTransactionId("TXN_" + UUID.randomUUID());
            order.setTotalAmount(serverTotal);

            if ("SSLCommerz".equals(paymentMethod)) {
                order.setPaymentStatus("Pending");
                order.setStatus("Pending Payment");
                orderRepository.save(order);
                String redirectUrl = sslCommerzService.initiatePayment(order);
                return ResponseEntity
                        .ok(Map.of("success", true, "redirectUrl", redirectUrl, "paymentMethod", "SSLCommerz"));
            } else {
                order.setPaymentStatus("Pending (COD)");
                order.setStatus("Pending");
                orderRepository.save(order);
                return ResponseEntity.ok(Map.of("success", true, "paymentMethod", "COD"));
            }
        } catch (Exception e) {
            logger.error("Checkout failed", e);
            return ResponseEntity.ok(Map.of("success", false, "message", "Checkout failed. Please try again."));
        }
    }
}
