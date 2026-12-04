package com.petscare.service;

import com.petscare.entity.Order;
import com.petscare.entity.PaymentConfig;
import com.petscare.repository.PaymentConfigRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Map;

@Service
public class SSLCommerzService {

    private static final Logger logger = LoggerFactory.getLogger(SSLCommerzService.class);

    @Autowired
    private PaymentConfigRepository paymentConfigRepository;

    @Value("${app.base-url:http://localhost:8085}")
    private String appBaseUrl;

    private final RestTemplate restTemplate;

    public SSLCommerzService() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10_000);
        factory.setReadTimeout(10_000);
        this.restTemplate = new RestTemplate(factory);
    }

    public String initiatePayment(Order order) {
        PaymentConfig config = paymentConfigRepository.findAll().stream().findFirst().orElse(null);
        if (config == null || config.getStoreId() == null || config.getStoreId().isBlank()) {
            throw new RuntimeException("Payment configuration not found");
        }

        return sendPaymentRequest(config, order.getTotalAmount(), order.getTransactionId(), order.getCustomerName(),
                order.getPhone(), "Pet Supplies", appBaseUrl + "/api/payment/success");
    }

    public String initiatePayment(com.petscare.entity.Donation donation) {
        PaymentConfig config = paymentConfigRepository.findAll().stream().findFirst().orElse(null);
        if (config == null || config.getStoreId() == null || config.getStoreId().isBlank()) {
            throw new RuntimeException("Payment configuration not found");
        }

        return sendPaymentRequest(config, donation.getAmount(), donation.getTransactionId(), donation.getDonorName(),
                donation.getPhone(), "Donation", appBaseUrl + "/api/donation/success");
    }

    private String sendPaymentRequest(PaymentConfig config, Double amount, String tranId, String cusName,
            String cusPhone, String product, String successUrl) {
        String baseUrl = config.isLive() ? "https://securepay.sslcommerz.com" : "https://sandbox.sslcommerz.com";
        String initiateUrl = baseUrl + "/gwprocess/v4/api.php";

        MultiValueMap<String, String> map = new LinkedMultiValueMap<>();
        map.add("store_id", config.getStoreId());
        map.add("store_passwd", config.getStorePassword());
        map.add("total_amount", String.valueOf(amount));
        map.add("currency", "BDT");
        map.add("tran_id", tranId);
        map.add("success_url", successUrl);
        map.add("fail_url", appBaseUrl + "/api/payment/fail");
        map.add("cancel_url", appBaseUrl + "/api/payment/cancel");
        map.add("cus_name", cusName != null ? cusName : "Customer");
        map.add("cus_email", "customer@petscare.local");
        map.add("cus_add1", "Dhaka");
        map.add("cus_add2", "Dhaka");
        map.add("cus_city", "Dhaka");
        map.add("cus_state", "Dhaka");
        map.add("cus_postcode", "1000");
        map.add("cus_country", "Bangladesh");
        map.add("cus_phone", cusPhone != null ? cusPhone : "");
        map.add("shipping_method", "NO");
        map.add("product_name", product);
        map.add("product_category", product);
        map.add("product_profile", "general");

        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> response = restTemplate.postForObject(initiateUrl, map, Map.class);
            if (response != null && "SUCCESS".equals(response.get("status"))) {
                return (String) response.get("GatewayPageURL");
            } else {
                throw new RuntimeException("Payment initiation failed");
            }
        } catch (Exception e) {
            logger.error("SSLCommerz initiation error", e);
            throw new RuntimeException("Payment initiation failed");
        }
    }

    /**
     * Validates an SSLCommerz transaction server-to-server, verifying status, transaction ID, currency, and amount.
     */
    public boolean validatePayment(String valId, String expectedTranId, Double expectedAmount) {
        if (valId == null || valId.isBlank() || expectedTranId == null || expectedTranId.isBlank()
                || expectedAmount == null || expectedAmount <= 0) {
            return false;
        }
        PaymentConfig config = paymentConfigRepository.findAll().stream().findFirst().orElse(null);
        if (config == null || config.getStoreId() == null || config.getStorePassword() == null) {
            return false;
        }

        String baseUrl = config.isLive() ? "https://securepay.sslcommerz.com" : "https://sandbox.sslcommerz.com";
        URI validateUri = UriComponentsBuilder.fromHttpUrl(baseUrl + "/validator/api/validationserverAPI.php")
                .queryParam("val_id", valId.trim())
                .queryParam("store_id", config.getStoreId())
                .queryParam("store_passwd", config.getStorePassword())
                .queryParam("format", "json")
                .build()
                .toUri();

        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> response = restTemplate.getForObject(validateUri, Map.class);
            if (response == null) {
                return false;
            }
            Object statusObj = response.get("status");
            String status = statusObj != null ? String.valueOf(statusObj) : "";
            if (!"VALID".equalsIgnoreCase(status) && !"VALIDATED".equalsIgnoreCase(status)) {
                return false;
            }

            Object tranIdObj = response.get("tran_id");
            if (tranIdObj == null || !expectedTranId.equals(String.valueOf(tranIdObj))) {
                logger.warn("Payment validation tran_id mismatch: expected {}", expectedTranId);
                return false;
            }

            Object currencyObj = response.get("currency_type") != null
                    ? response.get("currency_type")
                    : response.get("currency");
            if (currencyObj != null && !"BDT".equalsIgnoreCase(String.valueOf(currencyObj))) {
                logger.warn("Payment validation currency mismatch: {}", currencyObj);
                return false;
            }

            Object amountObj = response.get("currency_amount") != null
                    ? response.get("currency_amount")
                    : response.get("amount");
            if (amountObj == null) {
                return false;
            }
            double paidAmount = Double.parseDouble(String.valueOf(amountObj));
            if (paidAmount + 0.01 < expectedAmount) {
                logger.warn("Payment validation amount mismatch: expected {} got {}", expectedAmount, paidAmount);
                return false;
            }

            return true;
        } catch (Exception e) {
            logger.error("SSLCommerz validation error", e);
            return false;
        }
    }
}
