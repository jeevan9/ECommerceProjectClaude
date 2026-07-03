package com.ecommerce.userservice.dto;

import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * DTOs — Data Transfer Objects for User Service REST layer.
 *
 * INTERVIEW TALKING POINT — DTO vs Entity exposure:
 * - NEVER expose JPA entities directly via REST
 * - Reasons: circular JSON (bidirectional relationships), password leakage,
 *   tight coupling between API contract and DB schema
 * - DTOs decouple API contract from internal domain model
 * - MapStruct generates efficient DTO ↔ Entity mappings at compile time
 *   (no reflection overhead vs ModelMapper)
 *
 * NOTE on @NoArgsConstructor + @AllArgsConstructor on request DTOs:
 * - Jackson requires a no-args constructor to deserialize JSON into an object
 * - Lombok @Builder generates ONLY an all-args constructor by default
 * - Without @NoArgsConstructor, Jackson throws "Type definition error" → HTTP 500
 * - Fix: add both @NoArgsConstructor (for Jackson) + @AllArgsConstructor (for @Builder)
 * - Response DTOs (UserResponse, AuthResponse) are only serialized (not read from JSON)
 *   so they don't need the extra constructors
 */
public class UserDTOs {

    // ========== Request DTOs ==========

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RegisterRequest {

        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email format")
        @Size(max = 255)
        private String email;

        @NotBlank(message = "Username is required")
        @Size(min = 3, max = 100, message = "Username must be 3-100 characters")
        @Pattern(regexp = "^[a-zA-Z0-9_]+$", message = "Username can only contain letters, numbers, and underscores")
        private String username;

        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 100, message = "Password must be at least 8 characters")
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[@$!%*?&])[A-Za-z\\d@$!%*?&]{8,}$",
                 message = "Password must contain uppercase, lowercase, digit and special character")
        private String password;

        @NotBlank(message = "First name is required")
        @Size(max = 100)
        private String firstName;

        @NotBlank(message = "Last name is required")
        @Size(max = 100)
        private String lastName;

        @Pattern(regexp = "^\\+?[0-9]{10,15}$", message = "Invalid phone number")
        private String phoneNumber;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LoginRequest {

        @NotBlank(message = "Email is required")
        @Email
        private String email;

        @NotBlank(message = "Password is required")
        private String password;

        private String deviceInfo;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RefreshTokenRequest {
        @NotBlank(message = "Refresh token is required")
        private String refreshToken;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateProfileRequest {
        @Size(max = 100)
        private String firstName;

        @Size(max = 100)
        private String lastName;

        @Pattern(regexp = "^\\+?[0-9]{10,15}$")
        private String phoneNumber;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChangePasswordRequest {
        @NotBlank
        private String currentPassword;

        @NotBlank
        @Size(min = 8, max = 100)
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[@$!%*?&])[A-Za-z\\d@$!%*?&]{8,}$")
        private String newPassword;
    }

    // ========== Response DTOs ==========

    @Getter
    @Builder
    public static class UserResponse {
        private Long userId;
        private String email;
        private String username;
        private String firstName;
        private String lastName;
        private String phoneNumber;
        private String accountStatus;
        private boolean emailVerified;
        private String createdAt;
    }

    @Getter
    @Builder
    public static class AuthResponse {
        private String accessToken;
        private String refreshToken;
        private String tokenType;
        private long accessTokenExpiresIn;
        private UserResponse user;
    }
}
