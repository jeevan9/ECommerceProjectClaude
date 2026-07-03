package com.ecommerce.userservice.controller;

import com.ecommerce.common.response.ApiResponse;
import com.ecommerce.userservice.dto.UserDTOs;
import com.ecommerce.userservice.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * User REST Controller — exposes all user management endpoints.
 *
 * INTERVIEW TALKING POINT — Controller Design:
 * - Controllers are thin — no business logic, only:
 *   1. Accept request
 *   2. Delegate to service
 *   3. Wrap response in ApiResponse
 * - @Valid triggers Bean Validation on request body
 * - @PreAuthorize enforces RBAC at method level (from JWT roles)
 *
 * REST API Design:
 * POST /auth/register    → 201 Created + UserResponse
 * POST /auth/login       → 200 OK + AuthResponse (JWT tokens)
 * POST /auth/refresh     → 200 OK + AuthResponse (new access token)
 * GET  /users/me         → 200 OK + UserResponse (requires auth)
 * PUT  /users/me         → 200 OK + UserResponse (update profile)
 * POST /users/me/password → 204 No Content (change password)
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "User Management", description = "Authentication and user profile APIs")
public class UserController {

    private final AuthService authService;

    // =================== AUTH ENDPOINTS ===================

    @PostMapping("/auth/register")
    @Operation(summary = "Register a new customer account")
    public ResponseEntity<ApiResponse<UserDTOs.UserResponse>> register(
            @Valid @RequestBody UserDTOs.RegisterRequest request) {

        UserDTOs.UserResponse response = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(response, "User registered successfully"));
    }

    @PostMapping("/auth/login")
    @Operation(summary = "Login and obtain JWT tokens")
    public ResponseEntity<ApiResponse<UserDTOs.AuthResponse>> login(
            @Valid @RequestBody UserDTOs.LoginRequest request) {

        UserDTOs.AuthResponse response = authService.login(request);
        return ResponseEntity.ok(ApiResponse.success(response, "Login successful"));
    }

    @PostMapping("/auth/refresh")
    @Operation(summary = "Refresh access token using a valid refresh token")
    public ResponseEntity<ApiResponse<UserDTOs.AuthResponse>> refresh(
            @Valid @RequestBody UserDTOs.RefreshTokenRequest request) {

        UserDTOs.AuthResponse response = authService.refreshToken(request);
        return ResponseEntity.ok(ApiResponse.success(response, "Token refreshed successfully"));
    }

    // =================== USER PROFILE ENDPOINTS ===================

    @GetMapping("/users/me")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get current user profile",
               security = @SecurityRequirement(name = "bearerAuth"))
    public ResponseEntity<ApiResponse<UserDTOs.UserResponse>> getProfile(
            HttpServletRequest request) {

        Long userId = (Long) request.getAttribute("userId");
        UserDTOs.UserResponse response = authService.getProfile(userId);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PutMapping("/users/me")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Update user profile",
               security = @SecurityRequirement(name = "bearerAuth"))
    public ResponseEntity<ApiResponse<UserDTOs.UserResponse>> updateProfile(
            @Valid @RequestBody UserDTOs.UpdateProfileRequest updateRequest,
            HttpServletRequest request) {

        Long userId = (Long) request.getAttribute("userId");
        UserDTOs.UserResponse response = authService.updateProfile(userId, updateRequest);
        return ResponseEntity.ok(ApiResponse.success(response, "Profile updated"));
    }

    @PostMapping("/users/me/password")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Change password",
               security = @SecurityRequirement(name = "bearerAuth"))
    public ResponseEntity<ApiResponse<Void>> changePassword(
            @Valid @RequestBody UserDTOs.ChangePasswordRequest changeRequest,
            HttpServletRequest request) {

        Long userId = (Long) request.getAttribute("userId");
        authService.changePassword(userId, changeRequest);
        return ResponseEntity.noContent().build();
    }

    // Admin-only endpoint demonstrating RBAC
    @GetMapping("/admin/users/{userId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Admin: Get any user by ID",
               security = @SecurityRequirement(name = "bearerAuth"))
    public ResponseEntity<ApiResponse<UserDTOs.UserResponse>> getUserById(
            @PathVariable Long userId) {

        UserDTOs.UserResponse response = authService.getProfile(userId);
        return ResponseEntity.ok(ApiResponse.success(response));
    }
}
