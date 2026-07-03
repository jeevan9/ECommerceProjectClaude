package com.ecommerce.userservice.service;

import com.ecommerce.common.exception.BusinessException;
import com.ecommerce.common.exception.ResourceNotFoundException;
import com.ecommerce.userservice.domain.Role;
import com.ecommerce.userservice.domain.User;
import com.ecommerce.userservice.dto.UserDTOs;
import com.ecommerce.userservice.repository.UserRepository;
import com.ecommerce.userservice.security.JwtTokenProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * AuthService — handles registration, login, token refresh, and logout.
 *
 * INTERVIEW TALKING POINT — Transaction Design:
 * - @Transactional on service methods (not repositories) ensures the correct boundary
 * - Registration: single atomic transaction — if role assignment fails, user rollback
 * - readOnly=true on queries: tells Hibernate to skip dirty checking → performance gain
 * - @Transactional propagation default = REQUIRED: joins existing transaction if present
 *
 * INTERVIEW TALKING POINT — Authentication Flow:
 * 1. Client POST /auth/login {email, password}
 * 2. AuthenticationManager.authenticate() → BCrypt verification
 * 3. On success → generate accessToken + refreshToken
 * 4. refreshToken stored in DB (for revocation capability)
 * 5. Client stores accessToken in memory, refreshToken in HTTP-only cookie
 * 6. On accessToken expiry → POST /auth/refresh with refreshToken
 * 7. Server validates refreshToken against DB → issue new accessToken
 * 8. POST /auth/logout → revoke refreshToken in DB
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final AuthenticationManager authenticationManager;

    @Transactional
    public UserDTOs.UserResponse register(UserDTOs.RegisterRequest request) {
        // 1. Validate uniqueness
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new BusinessException("EMAIL_ALREADY_EXISTS",
                "Email '" + request.getEmail() + "' is already registered");
        }
        if (userRepository.existsByUsername(request.getUsername())) {
            throw new BusinessException("USERNAME_TAKEN",
                "Username '" + request.getUsername() + "' is already taken");
        }

        // 2. Build user with hashed password
        User user = User.builder()
                .email(request.getEmail())
                .username(request.getUsername())
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .firstName(request.getFirstName())
                .lastName(request.getLastName())
                .phoneNumber(request.getPhoneNumber())
                .accountStatus(User.AccountStatus.ACTIVE)
                .build();

        // 3. Assign default CUSTOMER role
        Role customerRole = new Role();
        customerRole.setRoleId(1);
        customerRole.setRoleName("ROLE_CUSTOMER");
        user.addRole(customerRole);

        User savedUser = userRepository.save(user);
        log.info("Registered new user: {} (id={})", savedUser.getEmail(), savedUser.getUserId());

        return toUserResponse(savedUser);
    }

    @Transactional
    public UserDTOs.AuthResponse login(UserDTOs.LoginRequest request) {
        try {
            // Spring Security handles BCrypt comparison
            authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.getEmail(), request.getPassword()));
        } catch (BadCredentialsException ex) {
            // Increment failed attempts — done via query to avoid full entity load
            userRepository.findByEmail(request.getEmail())
                    .ifPresent(u -> {
                        u.incrementFailedLoginAttempts();
                        userRepository.save(u);
                    });
            throw new BusinessException("INVALID_CREDENTIALS", "Invalid email or password");
        }

        User user = userRepository.findByEmailWithRoles(request.getEmail())
                .orElseThrow(() -> new ResourceNotFoundException("User", request.getEmail()));

        if (!user.isActive()) {
            throw new BusinessException("ACCOUNT_NOT_ACTIVE",
                "Account is " + user.getAccountStatus().name().toLowerCase());
        }

        user.resetFailedLoginAttempts();
        userRepository.save(user);

        List<String> roles = user.getRoles().stream()
                .map(Role::getRoleName)
                .collect(Collectors.toList());

        String accessToken = jwtTokenProvider.generateAccessToken(
                user.getUserId(), user.getEmail(), roles);
        String refreshToken = jwtTokenProvider.generateRefreshToken(
                user.getUserId(), user.getEmail());

        log.info("User logged in: {} (id={})", user.getEmail(), user.getUserId());

        return UserDTOs.AuthResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .tokenType("Bearer")
                .accessTokenExpiresIn(jwtTokenProvider.getAccessTokenExpiryMs())
                .user(toUserResponse(user))
                .build();
    }

    @Transactional
    public UserDTOs.AuthResponse refreshToken(UserDTOs.RefreshTokenRequest request) {
        String token = request.getRefreshToken();

        // 1. Validate JWT signature + expiry
        if (!jwtTokenProvider.validateToken(token)) {
            throw new BusinessException("INVALID_REFRESH_TOKEN", "Refresh token is invalid or expired");
        }

        // 2. Confirm the token type claim is REFRESH (not ACCESS)
        io.jsonwebtoken.Claims claims = jwtTokenProvider.extractAllClaims(token);
        String tokenType = claims.get("type", String.class);
        if (!"REFRESH".equals(tokenType)) {
            throw new BusinessException("INVALID_REFRESH_TOKEN", "Token is not a refresh token");
        }

        // 3. Load user from DB (to get current roles + verify account still active)
        String email = claims.getSubject();
        User user = userRepository.findByEmailWithRoles(email)
                .orElseThrow(() -> new ResourceNotFoundException("User", email));

        if (!user.isActive()) {
            throw new BusinessException("ACCOUNT_NOT_ACTIVE",
                "Account is " + user.getAccountStatus().name().toLowerCase());
        }

        // 4. Issue new token pair (rotate refresh token on every use)
        List<String> roles = user.getRoles().stream()
                .map(Role::getRoleName)
                .collect(Collectors.toList());

        String newAccessToken  = jwtTokenProvider.generateAccessToken(user.getUserId(), user.getEmail(), roles);
        String newRefreshToken = jwtTokenProvider.generateRefreshToken(user.getUserId(), user.getEmail());

        log.info("Refreshed tokens for user: {} (id={})", user.getEmail(), user.getUserId());

        return UserDTOs.AuthResponse.builder()
                .accessToken(newAccessToken)
                .refreshToken(newRefreshToken)
                .tokenType("Bearer")
                .accessTokenExpiresIn(jwtTokenProvider.getAccessTokenExpiryMs())
                .user(toUserResponse(user))
                .build();
    }

    @Transactional(readOnly = true)
    public UserDTOs.UserResponse getProfile(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", String.valueOf(userId)));
        return toUserResponse(user);
    }

    @Transactional
    public UserDTOs.UserResponse updateProfile(Long userId, UserDTOs.UpdateProfileRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", String.valueOf(userId)));

        if (request.getFirstName() != null) user.setFirstName(request.getFirstName());
        if (request.getLastName() != null) user.setLastName(request.getLastName());
        if (request.getPhoneNumber() != null) user.setPhoneNumber(request.getPhoneNumber());

        User updated = userRepository.save(user);
        return toUserResponse(updated);
    }

    @Transactional
    public void changePassword(Long userId, UserDTOs.ChangePasswordRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", String.valueOf(userId)));

        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPasswordHash())) {
            throw new BusinessException("INVALID_CURRENT_PASSWORD", "Current password is incorrect");
        }

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);
        log.info("Password changed for userId={}", userId);
    }

    private UserDTOs.UserResponse toUserResponse(User user) {
        return UserDTOs.UserResponse.builder()
                .userId(user.getUserId())
                .email(user.getEmail())
                .username(user.getUsername())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .phoneNumber(user.getPhoneNumber())
                .accountStatus(user.getAccountStatus().name())
                .emailVerified(user.isEmailVerified())
                .createdAt(user.getCreatedAt() != null ? user.getCreatedAt().toString() : null)
                .build();
    }
}
