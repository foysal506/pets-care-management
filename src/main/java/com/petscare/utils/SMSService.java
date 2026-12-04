package com.petscare.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

public class SMSService {
    private static final Logger logger = LoggerFactory.getLogger(SMSService.class);
    private static final String DEFAULT_API_URL = "http://bulksmsbd.net/api/smsapi";
    private static String apiUrl;
    private static String apiKey;
    private static String senderId;

    static {
        loadConfig();
    }

    private static void loadConfig() {
        apiUrl = System.getenv("SMS_API_URL");
        if (apiUrl == null || apiUrl.isBlank()) {
            apiUrl = DEFAULT_API_URL;
        }
        apiKey = System.getenv("SMS_API_KEY");
        senderId = System.getenv("SMS_SENDER_ID");

        if (apiKey == null || senderId == null) {
            Properties prop = new Properties();
            try (FileInputStream input = new FileInputStream("sms_config.properties")) {
                prop.load(input);
                if (apiKey == null) {
                    apiKey = prop.getProperty("api_key");
                }
                if (senderId == null) {
                    senderId = prop.getProperty("sender_id");
                }
                logger.info("Loaded SMS config from sms_config.properties");
            } catch (IOException ex) {
                logger.warn("SMS config file not found; set SMS_API_KEY and SMS_SENDER_ID environment variables");
            }
        } else {
            logger.info("Loaded SMS config from environment variables");
        }
    }

    private static String maskPhone(String phone) {
        if (phone == null || phone.length() < 4) {
            return "***";
        }
        return phone.substring(0, Math.min(3, phone.length())) + "****" + phone.substring(phone.length() - 2);
    }

    public static void sendSMS(String phone, String message) {
        if (apiKey == null || apiKey.isBlank() || apiKey.startsWith("REPLACE_WITH_")
                || senderId == null || senderId.isBlank()) {
            logger.warn("SMS skipped: SMS credentials are not configured.");
            return;
        }
        if (phone == null || phone.isBlank() || message == null || message.isBlank()) {
            return;
        }

        try {
            URL url = new URL(apiUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(10_000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");

            String urlParameters = "api_key=" + URLEncoder.encode(apiKey, StandardCharsets.UTF_8) +
                    "&senderid=" + URLEncoder.encode(senderId, StandardCharsets.UTF_8) +
                    "&number=" + URLEncoder.encode(phone, StandardCharsets.UTF_8) +
                    "&message=" + URLEncoder.encode(message, StandardCharsets.UTF_8);

            try (OutputStream os = conn.getOutputStream()) {
                byte[] input = urlParameters.getBytes(StandardCharsets.UTF_8);
                os.write(input, 0, input.length);
            }

            int responseCode = conn.getResponseCode();
            InputStream stream = responseCode >= 200 && responseCode < 300 ? conn.getInputStream() : conn.getErrorStream();
            StringBuilder response = new StringBuilder();
            if (stream != null) {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    String responseLine;
                    while ((responseLine = br.readLine()) != null) {
                        response.append(responseLine.trim());
                    }
                }
            }
            logger.info("SMS sent to {} -> HTTP {} ({})", maskPhone(phone), responseCode, response);
        } catch (Exception e) {
            logger.error("Failed to send SMS to {}: {}", maskPhone(phone), e.getMessage());
        }
    }
}
