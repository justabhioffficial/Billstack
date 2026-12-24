package com.billstack.service;

import com.billstack.common.exception.BadRequestException;
import com.billstack.common.exception.ConflictException;
import com.billstack.common.exception.ResourceNotFoundException;
import com.billstack.common.exception.UnauthorizedException;
import com.billstack.dto.*;
import com.billstack.email.EmailService;
import com.billstack.entity.AuditLog;
import com.billstack.entity.OtpVerification;
import com.billstack.entity.RefreshToken;
import com.billstack.entity.Subscription;
import com.billstack.entity.User;
import com.billstack.repository.AuditLogRepository;
import com.billstack.repository.OtpVerificationRepository;
import com.billstack.repository.RefreshTokenRepository;
import com.billstack.repository.SubscriptionRepository;
import com.billstack.repository.UserRepository;
import com.billstack.security.FirebaseTokenVerifier;
import com.billstack.security.JwtTokenProvider;
import com.billstack.security.PasswordPolicyValidator;
import com.billstack.security.TokenRevocationService;
import com.billstack.security.UserPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Set;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final Set<String> ALLOWED_OTP_PURPOSES = Set.of(
            "REGISTRATION_VERIFICATION",
            "LOGIN",
            "PASSWORD_RESET"
    );
    private static final int MAX_OTP_ATTEMPTS = 5;
    private static final int OTP_EXPIRY_MINUTES = 10;
    private static final int OTP_COOLDOWN_SECONDS = 30;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final AuditLogRepository auditLogRepository;
    private final OtpVerificationRepository otpVerificationRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;
    private final EmailService emailService;
    private final TokenRevocationService tokenRevocationService;
    private final FirebaseTokenVerifier firebaseTokenVerifier;
    private final TransactionTemplate requiresNewTx;
    // Pre-computed dummy BCrypt hash used to equalize login latency for unknown emails
    private final String dummyPasswordHash;

    public AuthService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            SubscriptionRepository subscriptionRepository,
            AuditLogRepository auditLogRepository,
            OtpVerificationRepository otpVerificationRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenProvider tokenProvider,
            EmailService emailService,
            TokenRevocationService tokenRevocationService,
            FirebaseTokenVerifier firebaseTokenVerifier,
            PlatformTransactionManager transactionManager
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.auditLogRepository = auditLogRepository;
        this.otpVerificationRepository = otpVerificationRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenProvider = tokenProvider;
        this.emailService = emailService;
        this.tokenRevocationService = tokenRevocationService;
        this.firebaseTokenVerifier = firebaseTokenVerifier;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.dummyPasswordHash = passwordEncoder.encode("DummyTimingEqualizer@99!");
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.getEmail());
        String name = request.getName() != null ? request.getName().trim() : "";
        if (name.isEmpty()) {
            throw new BadRequestException("Name is required.");
        }
        PasswordPolicyValidator.validate(request.getPassword());

        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("An account with this email address already exists. Please sign in.");
        }

        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setName(name);
        user.setBusinessType(trimOrNull(request.getBusinessType()));
        user.setCountry(request.getCountry() != null && !request.getCountry().isBlank() ? request.getCountry().trim() : "India");
        user.setCurrency(request.getCurrency() != null && !request.getCurrency().isBlank() ? request.getCurrency().trim().toUpperCase() : "INR");
        user.setRole("USER");
        user.setEmailVerified(false); // Must verify OTP before tokens are issued

        try {
            user = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("An account with this email address already exists. Please sign in.");
        }

        // Initialize default free subscription
        Subscription subscription = new Subscription();
        subscription.setUserId(user.getId());
        subscription.setPlan("FREE");
        subscription.setStatus("ACTIVE");
        subscription.setCurrentPeriodStart(LocalDateTime.now());
        subscription.setCurrentPeriodEnd(LocalDateTime.now().plusYears(1));
        subscriptionRepository.save(subscription);

        auditLogSafe(user.getId(), "USER_REGISTER", "User registered, pending email OTP verification");

        // Generate & send verification OTP (must succeed storing in DB)
        sendAndStoreOtp(email, "REGISTRATION_VERIFICATION");

        // Security: DO NOT issue access/refresh tokens until email is verified
        return new AuthResponse(null, null, 0L, UserDto.fromEntity(user));
    }

    @Transactional
    public AuthResponse verifyRegistrationOtp(VerifyOtpRequest request) {
        String email = normalizeEmail(request.getEmail());
        Optional<User> userOpt = userRepository.findByEmail(email);
        if (userOpt.isEmpty()) {
            throw new BadRequestException("Invalid or expired verification code.");
        }

        validateAndConsumeOtp(email, request.getOtp(), "REGISTRATION_VERIFICATION");

        User user = userOpt.get();
        if (!user.isEmailVerified()) {
            user.setEmailVerified(true);
            user = userRepository.save(user);
        }

        auditLogSafe(user.getId(), "EMAIL_VERIFIED", "User verified email via OTP");
        return issueTokensForUser(user);
    }

    @Transactional
    public void resendOtp(ResendOtpRequest request) {
        String email = normalizeEmail(request.getEmail());
        String purpose = request.getPurpose() != null && !request.getPurpose().isBlank()
                ? request.getPurpose().trim().toUpperCase()
                : "REGISTRATION_VERIFICATION";

        if (!ALLOWED_OTP_PURPOSES.contains(purpose)) {
            throw new BadRequestException("Invalid verification purpose.");
        }

        Optional<User> userOpt = userRepository.findByEmail(email);
        // Prevent email enumeration: silently return if account does not exist
        if (userOpt.isEmpty()) {
            return;
        }
        // Do not resend registration verification OTP for already-verified accounts
        if ("REGISTRATION_VERIFICATION".equals(purpose) && userOpt.get().isEmailVerified()) {
            return;
        }

        sendAndStoreOtp(email, purpose);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String email = normalizeEmail(request.getEmail());
        Optional<User> userOpt = userRepository.findByEmail(email);

        if (userOpt.isEmpty()) {
            // Equalize response timing to hinder email enumeration
            passwordEncoder.matches(request.getPassword(), dummyPasswordHash);
            throw new UnauthorizedException("Invalid email or password.");
        }

        User user = userOpt.get();
        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            auditLogSafe(user.getId(), "USER_LOGIN_FAILED", "Failed password login attempt");
            throw new UnauthorizedException("Invalid email or password.");
        }

        if (!user.isEmailVerified()) {
            try {
                sendAndStoreOtp(email, "REGISTRATION_VERIFICATION");
            } catch (BadRequestException cooldownEx) {
                log.debug("Verification OTP already within cooldown for {}", email);
            }
            throw new BadRequestException("Your email is not verified yet. A verification code has been sent to your email.");
        }

        auditLogSafe(user.getId(), "USER_LOGIN", "User logged in with password");
        return issueTokensForUser(user);
    }

    @Transactional
    public void requestLoginOtp(ForgotPasswordRequest request) {
        String email = normalizeEmail(request.getEmail());
        Optional<User> userOpt = userRepository.findByEmail(email);
        // Prevent email enumeration: return generic success even when email is not found
        if (userOpt.isEmpty()) {
            return;
        }
        sendAndStoreOtp(email, "LOGIN");
    }

    @Transactional
    public AuthResponse loginWithOtp(VerifyOtpRequest request) {
        String email = normalizeEmail(request.getEmail());
        Optional<User> userOpt = userRepository.findByEmail(email);
        if (userOpt.isEmpty()) {
            throw new BadRequestException("Invalid or expired verification code.");
        }

        validateAndConsumeOtp(email, request.getOtp(), "LOGIN");

        User user = userOpt.get();
        if (!user.isEmailVerified()) {
            user.setEmailVerified(true);
            user = userRepository.save(user);
        }

        auditLogSafe(user.getId(), "USER_LOGIN_OTP", "User logged in with OTP");
        return issueTokensForUser(user);
    }

    @Transactional
    public AuthResponse authenticateWithFirebase(FirebaseAuthRequest request) {
        FirebaseTokenVerifier.VerifiedFirebaseUser fbUser = firebaseTokenVerifier.verifyIdToken(request.getIdToken());
        if (!fbUser.emailVerified()) {
            throw new BadRequestException("Your email is not verified yet. Please click the verification link sent to your inbox.");
        }

        String email = normalizeEmail(fbUser.email());
        Optional<User> existingOpt = userRepository.findByEmail(email);
        User user;
        boolean isNewUser = false;

        if (existingOpt.isPresent()) {
            user = existingOpt.get();
            if (!user.isEmailVerified()) {
                user.setEmailVerified(true);
                user = userRepository.save(user);
            }
        } else {
            isNewUser = true;
            user = new User();
            user.setEmail(email);
            // Random unguessable password hash since Firebase owns credential authentication
            byte[] randomBytes = new byte[32];
            SECURE_RANDOM.nextBytes(randomBytes);
            String randomSecret = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
            user.setPasswordHash(passwordEncoder.encode(randomSecret));

            String resolvedName = trimOrNull(request.getName());
            if (resolvedName == null) resolvedName = trimOrNull(fbUser.name());
            if (resolvedName == null) resolvedName = email.substring(0, Math.max(1, email.indexOf('@')));
            user.setName(resolvedName);
            user.setBusinessType(trimOrNull(request.getBusinessType()));
            user.setCountry(request.getCountry() != null && !request.getCountry().isBlank() ? request.getCountry().trim() : "India");
            user.setCurrency(request.getCurrency() != null && !request.getCurrency().isBlank() ? request.getCurrency().trim().toUpperCase() : "INR");
            user.setRole("USER");
            user.setEmailVerified(true);

            try {
                user = userRepository.saveAndFlush(user);
            } catch (DataIntegrityViolationException ex) {
                user = userRepository.findByEmail(email)
                        .orElseThrow(() -> new ConflictException("An account with this email already exists."));
                isNewUser = false;
            }

            if (isNewUser) {
                Subscription subscription = new Subscription();
                subscription.setUserId(user.getId());
                subscription.setPlan("FREE");
                subscription.setStatus("ACTIVE");
                subscription.setCurrentPeriodStart(LocalDateTime.now());
                subscription.setCurrentPeriodEnd(LocalDateTime.now().plusYears(1));
                subscriptionRepository.save(subscription);
            }
        }

        auditLogSafe(user.getId(), isNewUser ? "USER_REGISTER_FIREBASE" : "USER_LOGIN_FIREBASE",
                "Authenticated via Firebase (" + fbUser.provider() + ")");
        return issueTokensForUser(user);
    }

    @Transactional
    public void forgotPassword(ForgotPasswordRequest request) {
        String email = normalizeEmail(request.getEmail());
        Optional<User> userOpt = userRepository.findByEmail(email);
        // Prevent email enumeration: never reveal whether the email is registered
        if (userOpt.isEmpty()) {
            return;
        }
        sendAndStoreOtp(email, "PASSWORD_RESET");
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        String email = normalizeEmail(request.getEmail());
        PasswordPolicyValidator.validate(request.getNewPassword());

        Optional<User> userOpt = userRepository.findByEmail(email);
        if (userOpt.isEmpty()) {
            throw new BadRequestException("Invalid or expired password reset code.");
        }

        validateAndConsumeOtp(email, request.getOtp(), "PASSWORD_RESET");

        User user = userOpt.get();
        if (passwordEncoder.matches(request.getNewPassword(), user.getPasswordHash())) {
            throw new BadRequestException("New password must be different from your current password.");
        }
        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);

        // Revoke all refresh tokens & previously issued access tokens
        refreshTokenRepository.deleteByUserId(user.getId());
        tokenRevocationService.revokeAllForUser(user.getId());

        auditLogSafe(user.getId(), "PASSWORD_RESET", "User reset password successfully");
    }

    @Transactional
    public void changePassword(String userId, ChangePasswordRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPasswordHash())) {
            throw new BadRequestException("Current password does not match.");
        }

        PasswordPolicyValidator.validate(request.getNewPassword());
        if (passwordEncoder.matches(request.getNewPassword(), user.getPasswordHash())) {
            throw new BadRequestException("New password must be different from your current password.");
        }

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);

        // Invalidate existing sessions after password change
        refreshTokenRepository.deleteByUserId(user.getId());
        tokenRevocationService.revokeAllForUser(user.getId());

        auditLogSafe(user.getId(), "PASSWORD_CHANGE", "User changed password successfully");
    }

    @Transactional
    public AuthResponse refreshToken(RefreshTokenRequest request) {
        String tokenStr = request.getRefreshToken();
        if (!tokenProvider.validateRefreshToken(tokenStr)) {
            throw new UnauthorizedException("Invalid or expired refresh token.");
        }

        String tokenHash = sha256Hex(tokenStr);
        RefreshToken stored = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new UnauthorizedException("Refresh token has been revoked or is invalid."));

        if (stored.getRevokedAt() != null || stored.getExpiresAt().isBefore(LocalDateTime.now())) {
            refreshTokenRepository.deleteByUserId(stored.getUserId());
            throw new UnauthorizedException("Refresh token has expired or been revoked. Please sign in again.");
        }

        String userId = tokenProvider.getUserIdFromToken(tokenStr);
        if (!userId.equals(stored.getUserId())) {
            throw new UnauthorizedException("Invalid refresh token.");
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UnauthorizedException("Account no longer exists."));

        if (!user.isEmailVerified()) {
            throw new UnauthorizedException("Email verification required.");
        }

        // Rotate refresh token (old token is deleted by issueTokensForUser -> saveRefreshToken)
        return issueTokensForUser(user);
    }

    @Transactional
    public void logout(String userId, String bearerAccessToken, String refreshTokenStr) {
        String resolvedUserId = userId;
        if (resolvedUserId == null && bearerAccessToken != null && tokenProvider.validateAccessToken(bearerAccessToken)) {
            resolvedUserId = tokenProvider.getUserIdFromToken(bearerAccessToken);
        }
        if (bearerAccessToken != null && tokenProvider.validateToken(bearerAccessToken)) {
            try {
                String jti = tokenProvider.getTokenIdFromToken(bearerAccessToken);
                Instant exp = tokenProvider.getExpirationFromToken(bearerAccessToken);
                tokenRevocationService.revokeToken(jti, exp);
            } catch (Exception ignored) {}
        }
        if (refreshTokenStr != null && !refreshTokenStr.isBlank()) {
            String hash = sha256Hex(refreshTokenStr);
            refreshTokenRepository.findByTokenHash(hash).ifPresent(rt -> {
                refreshTokenRepository.deleteByUserId(rt.getUserId());
            });
        }
        if (resolvedUserId != null) {
            refreshTokenRepository.deleteByUserId(resolvedUserId);
            tokenRevocationService.revokeAllForUser(resolvedUserId);
            auditLogSafe(resolvedUserId, "USER_LOGOUT", "User logged out");
        }
    }

    @Transactional
    public void logout(String userId) {
        logout(userId, null, null);
    }

    @Transactional(readOnly = true)
    public UserDto getUserProfile(String userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        return UserDto.fromEntity(user);
    }

    @Transactional
    public UserDto updateUserProfile(String userId, UpdateUserRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        if (request.getName() != null) {
            String trimmed = request.getName().trim();
            if (trimmed.isEmpty()) {
                throw new BadRequestException("Name cannot be blank.");
            }
            user.setName(trimmed);
        }
        if (request.getBusinessType() != null) user.setBusinessType(request.getBusinessType().trim());
        if (request.getCountry() != null && !request.getCountry().isBlank()) user.setCountry(request.getCountry().trim());
        if (request.getCurrency() != null && !request.getCurrency().isBlank()) user.setCurrency(request.getCurrency().trim().toUpperCase());

        user = userRepository.save(user);
        auditLogSafe(userId, "PROFILE_UPDATED", "User updated profile");
        return UserDto.fromEntity(user);
    }

    @Transactional
    public void deleteAccount(String userId, DeleteAccountRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new BadRequestException("Password is incorrect. Account was not deleted.");
        }

        String email = user.getEmail();
        refreshTokenRepository.deleteByUserId(userId);
        otpVerificationRepository.deleteByEmailIgnoreCase(email);
        tokenRevocationService.revokeAllForUser(userId);
        userRepository.delete(user);
        auditLogSafe(null, "USER_DELETED", "User account deleted: " + userId);
    }

    private AuthResponse issueTokensForUser(User user) {
        UserPrincipal principal = UserPrincipal.create(user);
        String accessToken = tokenProvider.generateAccessToken(principal);
        String refreshTokenStr = tokenProvider.generateRefreshToken(principal);
        saveRefreshToken(user.getId(), refreshTokenStr);
        return new AuthResponse(accessToken, refreshTokenStr, tokenProvider.getExpirationMs(), UserDto.fromEntity(user));
    }

    private void sendAndStoreOtp(String email, String purpose) {
        String rawOtp = generateRandom6DigitOtp();
        String hashedOtp = sha256Hex(rawOtp);

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plusMinutes(OTP_EXPIRY_MINUTES);
        LocalDateTime cooldownUntil = now.plusSeconds(OTP_COOLDOWN_SECONDS);

        // Enforce 30s resend cooldown check
        Optional<OtpVerification> existingOpt = otpVerificationRepository.findLatestValidOtp(email, purpose, now);
        if (existingOpt.isPresent()) {
            OtpVerification existing = existingOpt.get();
            if (existing.getResendCooldownUntil() != null && existing.getResendCooldownUntil().isAfter(now)) {
                throw new BadRequestException("Please wait 30 seconds before requesting another verification code.");
            }
        }

        // Invalidate previous OTPs for this purpose and store the new hashed OTP
        otpVerificationRepository.invalidatePreviousOtps(email, purpose);
        OtpVerification otpVerification = new OtpVerification(email, purpose, hashedOtp, expiresAt, cooldownUntil);
        otpVerificationRepository.saveAndFlush(otpVerification);

        // Dispatch via Email Service (failures logged, OTP remains valid in DB)
        try {
            emailService.sendOtpEmail(email, rawOtp, purpose);
        } catch (Exception ex) {
            log.warn("Email dispatch warning for {}: {}", purpose, ex.getMessage());
        }
    }

    private void validateAndConsumeOtp(String email, String rawOtp, String purpose) {
        if (rawOtp == null || !rawOtp.trim().matches("^[0-9]{6}$")) {
            throw new BadRequestException("Verification code must be a 6-digit number.");
        }
        String trimmedOtp = rawOtp.trim();

        // Execute lookup/attempt increment/consumption in REQUIRES_NEW so failed attempts
        // are NEVER rolled back when BadRequestException is thrown!
        String errorMessage = requiresNewTx.execute(status -> {
            Optional<OtpVerification> otpOpt = otpVerificationRepository.findLatestValidOtp(email, purpose, LocalDateTime.now());
            if (otpOpt.isEmpty()) {
                return "Invalid or expired verification code. Please request a new one.";
            }

            OtpVerification otp = otpOpt.get();
            if (otp.isConsumed() || otp.getExpiresAt().isBefore(LocalDateTime.now())) {
                return "Invalid or expired verification code. Please request a new one.";
            }

            if (otp.getAttemptCount() >= MAX_OTP_ATTEMPTS) {
                otp.setConsumed(true);
                otpVerificationRepository.saveAndFlush(otp);
                return "Maximum verification attempts exceeded. Please request a new code.";
            }

            byte[] expectedHash = otp.getOtpHash().getBytes(StandardCharsets.UTF_8);
            byte[] providedHash = sha256Hex(trimmedOtp).getBytes(StandardCharsets.UTF_8);

            if (!MessageDigest.isEqual(expectedHash, providedHash)) {
                int newCount = otp.getAttemptCount() + 1;
                otp.setAttemptCount(newCount);
                if (newCount >= MAX_OTP_ATTEMPTS) {
                    otp.setConsumed(true);
                }
                otpVerificationRepository.saveAndFlush(otp);
                return newCount >= MAX_OTP_ATTEMPTS
                        ? "Maximum verification attempts exceeded. Please request a new code."
                        : "Invalid verification code. Please check and try again.";
            }

            // Single-use: consume immediately
            otp.setConsumed(true);
            otpVerificationRepository.saveAndFlush(otp);
            return null;
        });

        if (errorMessage != null) {
            throw new BadRequestException(errorMessage);
        }
    }

    private String generateRandom6DigitOtp() {
        int number = 100000 + SECURE_RANDOM.nextInt(900000);
        return String.valueOf(number);
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 digest unavailable", e);
        }
    }

    private void saveRefreshToken(String userId, String tokenStr) {
        refreshTokenRepository.deleteByUserId(userId);
        RefreshToken token = new RefreshToken();
        token.setUserId(userId);
        token.setTokenHash(sha256Hex(tokenStr)); // Store SHA-256 hash, NEVER plaintext JWT
        token.setExpiresAt(LocalDateTime.now().plusDays(7));
        refreshTokenRepository.save(token);
    }

    private String normalizeEmail(String email) {
        if (email == null) return "";
        return email.toLowerCase().trim();
    }

    private String trimOrNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private void auditLogSafe(String userId, String action, String details) {
        try {
            auditLogRepository.save(new AuditLog(userId, action, "USER", userId, details));
        } catch (Exception ex) {
            log.warn("Audit log write warning: {}", ex.getMessage());
        }
    }
}
