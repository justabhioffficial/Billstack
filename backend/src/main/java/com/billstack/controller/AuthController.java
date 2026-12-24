package com.billstack.controller;

import com.billstack.common.ApiResponse;
import com.billstack.dto.*;
import com.billstack.security.RateLimitService;
import com.billstack.security.UserPrincipal;
import com.billstack.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private static final long WINDOW_15_MIN = 15 * 60L;

    private final AuthService authService;
    private final RateLimitService rateLimitService;

    public AuthController(AuthService authService, RateLimitService rateLimitService) {
        this.authService = authService;
        this.rateLimitService = rateLimitService;
    }

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AuthResponse>> register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletRequest httpRequest
    ) {
        String ip = extractClientIp(httpRequest);
        rateLimitService.checkRateLimit("register:ip:" + ip, 15, WINDOW_15_MIN,
                "Too many registration attempts. Please try again later.");
        AuthResponse response = authService.register(request);
        return ResponseEntity.ok(ApiResponse.success(response,
                "Registration successful. Please verify the 6-digit code sent to your email."));
    }

    @PostMapping("/verify-registration-otp")
    public ResponseEntity<ApiResponse<AuthResponse>> verifyRegistrationOtp(
            @Valid @RequestBody VerifyOtpRequest request,
            HttpServletRequest httpRequest
    ) {
        String ip = extractClientIp(httpRequest);
        String email = normalize(request.getEmail());
        rateLimitService.checkRateLimit("otp-verify:ip:" + ip, 30, WINDOW_15_MIN,
                "Too many verification attempts. Please try again later.");
        rateLimitService.checkRateLimit("otp-verify:email:" + email, 10, WINDOW_15_MIN,
                "Too many verification attempts for this email. Please wait and try again.");
        AuthResponse response = authService.verifyRegistrationOtp(request);
        return ResponseEntity.ok(ApiResponse.success(response, "Email verified successfully!"));
    }

    @PostMapping("/resend-otp")
    public ResponseEntity<ApiResponse<Void>> resendOtp(
            @Valid @RequestBody ResendOtpRequest request,
            HttpServletRequest httpRequest
    ) {
        String ip = extractClientIp(httpRequest);
        String email = normalize(request.getEmail());
        rateLimitService.checkRateLimit("otp-send:ip:" + ip, 20, WINDOW_15_MIN,
                "Too many code requests. Please try again later.");
        rateLimitService.checkRateLimit("otp-send:email:" + email, 5, WINDOW_15_MIN,
                "Too many code requests for this email. Please try again later.");
        authService.resendOtp(request);
        return ResponseEntity.ok(ApiResponse.success(null,
                "If an account exists for this email, a new verification code has been sent."));
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthResponse>> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest
    ) {
        String ip = extractClientIp(httpRequest);
        String email = normalize(request.getEmail());
        rateLimitService.checkRateLimit("login:ip:" + ip, 30, WINDOW_15_MIN,
                "Too many login attempts. Please try again later.");
        rateLimitService.checkRateLimit("login:email:" + email + ":" + ip, 10, WINDOW_15_MIN,
                "Too many failed login attempts for this account. Please try again in 15 minutes.");
        AuthResponse response = authService.login(request);
        return ResponseEntity.ok(ApiResponse.success(response, "Login successful"));
    }

    @PostMapping("/firebase")
    public ResponseEntity<ApiResponse<AuthResponse>> firebaseAuth(
            @Valid @RequestBody FirebaseAuthRequest request,
            HttpServletRequest httpRequest
    ) {
        String ip = extractClientIp(httpRequest);
        rateLimitService.checkRateLimit("firebase:ip:" + ip, 30, WINDOW_15_MIN,
                "Too many authentication attempts. Please try again later.");
        AuthResponse response = authService.authenticateWithFirebase(request);
        return ResponseEntity.ok(ApiResponse.success(response, "Authentication successful"));
    }

    @PostMapping("/request-login-otp")
    public ResponseEntity<ApiResponse<Void>> requestLoginOtp(
            @Valid @RequestBody ForgotPasswordRequest request,
            HttpServletRequest httpRequest
    ) {
        String ip = extractClientIp(httpRequest);
        String email = normalize(request.getEmail());
        rateLimitService.checkRateLimit("otp-send:ip:" + ip, 20, WINDOW_15_MIN,
                "Too many code requests. Please try again later.");
        rateLimitService.checkRateLimit("otp-send:email:" + email, 5, WINDOW_15_MIN,
                "Too many code requests for this email. Please try again later.");
        authService.requestLoginOtp(request);
        return ResponseEntity.ok(ApiResponse.success(null,
                "If an account exists for this email, a login code has been sent."));
    }

    @PostMapping("/login-with-otp")
    public ResponseEntity<ApiResponse<AuthResponse>> loginWithOtp(
            @Valid @RequestBody VerifyOtpRequest request,
            HttpServletRequest httpRequest
    ) {
        String ip = extractClientIp(httpRequest);
        String email = normalize(request.getEmail());
        rateLimitService.checkRateLimit("otp-verify:ip:" + ip, 30, WINDOW_15_MIN,
                "Too many verification attempts. Please try again later.");
        rateLimitService.checkRateLimit("otp-verify:email:" + email, 10, WINDOW_15_MIN,
                "Too many verification attempts for this email. Please wait and try again.");
        AuthResponse response = authService.loginWithOtp(request);
        return ResponseEntity.ok(ApiResponse.success(response, "OTP login successful"));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<ApiResponse<Void>> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request,
            HttpServletRequest httpRequest
    ) {
        String ip = extractClientIp(httpRequest);
        String email = normalize(request.getEmail());
        rateLimitService.checkRateLimit("otp-send:ip:" + ip, 20, WINDOW_15_MIN,
                "Too many password reset requests. Please try again later.");
        rateLimitService.checkRateLimit("otp-send:email:" + email, 5, WINDOW_15_MIN,
                "Too many password reset requests for this email. Please try again later.");
        authService.forgotPassword(request);
        return ResponseEntity.ok(ApiResponse.success(null,
                "If an account exists for this email, a password reset code has been sent."));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<ApiResponse<Void>> resetPassword(
            @Valid @RequestBody ResetPasswordRequest request,
            HttpServletRequest httpRequest
    ) {
        String ip = extractClientIp(httpRequest);
        String email = normalize(request.getEmail());
        rateLimitService.checkRateLimit("otp-verify:ip:" + ip, 30, WINDOW_15_MIN,
                "Too many reset attempts. Please try again later.");
        rateLimitService.checkRateLimit("otp-verify:email:" + email, 10, WINDOW_15_MIN,
                "Too many reset attempts for this email. Please wait and try again.");
        authService.resetPassword(request);
        return ResponseEntity.ok(ApiResponse.success(null,
                "Password reset successfully. You can now sign in with your new password."));
    }

    @PostMapping("/change-password")
    public ResponseEntity<ApiResponse<Void>> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        authService.changePassword(currentUser.getId(), request);
        return ResponseEntity.ok(ApiResponse.success(null,
                "Password changed successfully. Please sign in again on other devices."));
    }

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<AuthResponse>> refreshToken(
            @Valid @RequestBody RefreshTokenRequest request,
            HttpServletRequest httpRequest
    ) {
        String ip = extractClientIp(httpRequest);
        rateLimitService.checkRateLimit("refresh:ip:" + ip, 60, WINDOW_15_MIN,
                "Too many token refresh requests. Please try again later.");
        AuthResponse response = authService.refreshToken(request);
        return ResponseEntity.ok(ApiResponse.success(response, "Token refreshed successfully"));
    }

    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @RequestBody(required = false) RefreshTokenRequest body,
            HttpServletRequest httpRequest
    ) {
        String bearer = null;
        String authHeader = httpRequest.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            bearer = authHeader.substring(7).trim();
        }
        String refreshToken = body != null ? body.getRefreshToken() : null;
        authService.logout(currentUser != null ? currentUser.getId() : null, bearer, refreshToken);
        return ResponseEntity.ok(ApiResponse.success(null, "Logged out successfully"));
    }

    private String normalize(String email) {
        return email == null ? "" : email.toLowerCase().trim();
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }
}
