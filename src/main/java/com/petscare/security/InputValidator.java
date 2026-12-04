package com.petscare.security;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * Centralized input validation and sanitization helpers used across controllers.
 */
public final class InputValidator {

    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]{3,50}$");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^[0-9+\\-\\s()]{7,20}$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern IMAGE_DATA_URL_PATTERN = Pattern.compile(
            "^data:image/(png|jpeg|jpg|gif|webp);base64,[A-Za-z0-9+/=\\r\\n]+$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SAFE_LOCAL_IMAGE_PATTERN = Pattern.compile(
            "^/(images|icons)/[A-Za-z0-9_./\\-]+\\.(png|jpg|jpeg|gif|webp)$",
            Pattern.CASE_INSENSITIVE);

    private static final int MAX_IMAGE_CHARS = 3_000_000; // ~2.2 MB binary

    public static final Set<String> ALLOWED_GENDERS = Set.of("M", "F", "Male", "Female", "Other");
    public static final Set<String> ALLOWED_ORDER_STATUSES = Set.of(
            "Pending", "Pending Payment", "Paid", "Processing", "Approved",
            "Out for Delivery", "Shipped", "Delivered", "Rejected", "Cancelled");
    public static final Set<String> ALLOWED_TREATMENT_STATUSES = Set.of(
            "Pending", "Rescue Assigned", "RescueRequested", "Rescued",
            "Awaiting Doctor", "Under Treatment", "Completed", "Moved to Adoption", "Cancelled");
    public static final Set<String> ALLOWED_ADOPTION_DECISIONS = Set.of("Approved", "Rejected");

    private InputValidator() {
    }

    public static boolean isValidUsername(String username) {
        return username != null && USERNAME_PATTERN.matcher(username.trim()).matches();
    }

    /**
     * Requires 8..72 characters (72 is BCrypt's max input length) with at least one letter and one digit.
     */
    public static boolean isValidPassword(String password) {
        if (password == null || password.length() < 8 || password.length() > 72) {
            return false;
        }
        boolean hasLetter = false;
        boolean hasDigit = false;
        for (int i = 0; i < password.length(); i++) {
            char ch = password.charAt(i);
            if (Character.isISOControl(ch)) {
                return false;
            }
            if (Character.isLetter(ch)) {
                hasLetter = true;
            } else if (Character.isDigit(ch)) {
                hasDigit = true;
            }
        }
        return hasLetter && hasDigit;
    }

    public static String passwordPolicyMessage() {
        return "Password must be 8-72 characters and include both letters and numbers.";
    }

    public static boolean isValidPhone(String phone) {
        return phone != null && PHONE_PATTERN.matcher(phone.trim()).matches();
    }

    public static boolean isValidOptionalEmail(String email) {
        if (email == null || email.trim().isEmpty()) {
            return true;
        }
        String trimmed = email.trim();
        return trimmed.length() <= 100 && EMAIL_PATTERN.matcher(trimmed).matches();
    }

    public static String sanitizeText(String input, int maxLen) {
        if (input == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(Math.min(input.length(), maxLen));
        for (int i = 0; i < input.length() && sb.length() < maxLen; i++) {
            char ch = input.charAt(i);
            if (ch == '\n' || ch == '\r' || ch == '\t' || !Character.isISOControl(ch)) {
                sb.append(ch);
            }
        }
        return sb.toString().trim();
    }

    public static String sanitizeSingleLine(String input, int maxLen) {
        if (input == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(Math.min(input.length(), maxLen));
        for (int i = 0; i < input.length() && sb.length() < maxLen; i++) {
            char ch = input.charAt(i);
            if (!Character.isISOControl(ch)) {
                sb.append(ch);
            }
        }
        return sb.toString().trim();
    }

    public static boolean isValidOptionalImage(String image) {
        if (image == null || image.trim().isEmpty()) {
            return true;
        }
        String trimmed = image.trim();
        if (trimmed.length() > MAX_IMAGE_CHARS) {
            return false;
        }
        return IMAGE_DATA_URL_PATTERN.matcher(trimmed).matches()
                || SAFE_LOCAL_IMAGE_PATTERN.matcher(trimmed).matches();
    }

    public static boolean isBcryptHash(String password) {
        return password != null
                && password.length() >= 59
                && (password.startsWith("$2a$") || password.startsWith("$2b$") || password.startsWith("$2y$"));
    }
}
