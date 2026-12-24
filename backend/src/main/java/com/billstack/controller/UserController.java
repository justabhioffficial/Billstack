package com.billstack.controller;

import com.billstack.common.ApiResponse;
import com.billstack.dto.DeleteAccountRequest;
import com.billstack.dto.UpdateUserRequest;
import com.billstack.dto.UserDto;
import com.billstack.security.UserPrincipal;
import com.billstack.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/me")
public class UserController {

    private final AuthService authService;

    public UserController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<UserDto>> getCurrentUser(@AuthenticationPrincipal UserPrincipal currentUser) {
        UserDto user = authService.getUserProfile(currentUser.getId());
        return ResponseEntity.ok(ApiResponse.success(user));
    }

    @PutMapping
    public ResponseEntity<ApiResponse<UserDto>> updateProfile(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @Valid @RequestBody UpdateUserRequest request
    ) {
        UserDto user = authService.updateUserProfile(currentUser.getId(), request);
        return ResponseEntity.ok(ApiResponse.success(user, "Profile updated successfully"));
    }

    @DeleteMapping
    public ResponseEntity<ApiResponse<Void>> deleteAccount(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @Valid @RequestBody DeleteAccountRequest request
    ) {
        authService.deleteAccount(currentUser.getId(), request);
        return ResponseEntity.ok(ApiResponse.success(null, "Account deleted successfully"));
    }
}
