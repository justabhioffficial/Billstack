package com.billstack.security;

import com.billstack.common.exception.BadRequestException;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

public final class PasswordPolicyValidator {

    private static final int MIN_LENGTH = 8;
    private static final int MAX_BYTES = 72; // BCrypt input limit

    private static final Pattern UPPER = Pattern.compile("[A-Z]");
    private static final Pattern LOWER = Pattern.compile("[a-z]");
    private static final Pattern DIGIT = Pattern.compile("[0-9]");
    private static final Pattern SPECIAL = Pattern.compile("[^A-Za-z0-9\\s]");

    private PasswordPolicyValidator() {}

    public static void validate(String password) {
        if (password == null || password.isBlank()) {
            throw new BadRequestException("Password is required.");
        }
        if (password.length() < MIN_LENGTH) {
            throw new BadRequestException("Password must be at least 8 characters long.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new BadRequestException("Password must not exceed 72 characters.");
        }
        if (!UPPER.matcher(password).find()
                || !LOWER.matcher(password).find()
                || !DIGIT.matcher(password).find()
                || !SPECIAL.matcher(password).find()) {
            throw new BadRequestException("Password must include at least one uppercase letter, one lowercase letter, one number, and one special character.");
        }
    }
}
