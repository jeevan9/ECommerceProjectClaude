package com.ecommerce.userservice.domain;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

/**
 * User entity — core identity aggregate root.
 *
 * INTERVIEW TALKING POINT — Optimistic vs Pessimistic Locking:
 * - @Version enables OPTIMISTIC locking (our choice)
 * - Optimistic: no DB lock held during transaction; conflict detected on UPDATE
 * - Best for: high-read, low-conflict scenarios (typical for user profile updates)
 * - Pessimistic: SELECT FOR UPDATE; use when conflicts are frequent (e.g., inventory reservation)
 * - Inventory Service uses PESSIMISTIC_WRITE to prevent overselling
 *
 * DESIGN: Account status lifecycle:
 * ACTIVE → INACTIVE (user deactivates)
 * ACTIVE → LOCKED (too many failed login attempts — brute force protection)
 * LOCKED → ACTIVE (admin unlock or time-based unlock)
 */
@Entity
@Table(
    name = "USERS",
    schema = "USER_SERVICE",
    indexes = {
        @Index(name = "IDX_USERS_EMAIL", columnList = "EMAIL", unique = true),
        @Index(name = "IDX_USERS_STATUS", columnList = "ACCOUNT_STATUS")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "userId")
@ToString(exclude = {"passwordHash", "roles", "addresses"})
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "users_seq")
    @SequenceGenerator(name = "users_seq", sequenceName = "USER_SERVICE.USERS_SEQ", allocationSize = 50)
    @Column(name = "USER_ID")
    private Long userId;

    @Column(name = "EMAIL", nullable = false, unique = true, length = 255)
    private String email;

    @Column(name = "USERNAME", nullable = false, unique = true, length = 100)
    private String username;

    @Column(name = "PASSWORD_HASH", nullable = false)
    private String passwordHash;

    @Column(name = "FIRST_NAME", nullable = false, length = 100)
    private String firstName;

    @Column(name = "LAST_NAME", nullable = false, length = 100)
    private String lastName;

    @Column(name = "PHONE_NUMBER", length = 20)
    private String phoneNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "ACCOUNT_STATUS", nullable = false, length = 20)
    @Builder.Default
    private AccountStatus accountStatus = AccountStatus.ACTIVE;

    @Column(name = "EMAIL_VERIFIED")
    @Builder.Default
    private boolean emailVerified = false;

    @Column(name = "FAILED_LOGIN_ATTEMPTS")
    @Builder.Default
    private int failedLoginAttempts = 0;

    @Column(name = "LAST_LOGIN_AT")
    private Instant lastLoginAt;

    /**
     * OPTIMISTIC LOCKING — prevents lost updates.
     * If two transactions read version=5 and both try to update,
     * the second one gets OptimisticLockException (version mismatch).
     */
    @Version
    @Column(name = "VERSION", nullable = false)
    private Long version;

    @CreationTimestamp
    @Column(name = "CREATED_AT", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "UPDATED_AT", nullable = false)
    private Instant updatedAt;

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
        name = "USER_ROLES",
        schema = "USER_SERVICE",
        joinColumns = @JoinColumn(name = "USER_ID"),
        inverseJoinColumns = @JoinColumn(name = "ROLE_ID")
    )
    @Builder.Default
    private Set<Role> roles = new HashSet<>();

    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private Set<UserAddress> addresses = new HashSet<>();

    // ========== Business Logic Methods ==========

    public void incrementFailedLoginAttempts() {
        this.failedLoginAttempts++;
        if (this.failedLoginAttempts >= 5) {
            this.accountStatus = AccountStatus.LOCKED;
        }
    }

    public void resetFailedLoginAttempts() {
        this.failedLoginAttempts = 0;
        this.lastLoginAt = Instant.now();
    }

    public boolean isActive() {
        return AccountStatus.ACTIVE == this.accountStatus;
    }

    public void addRole(Role role) {
        this.roles.add(role);
    }

    public String getFullName() {
        return firstName + " " + lastName;
    }

    public enum AccountStatus {
        ACTIVE, INACTIVE, LOCKED, SUSPENDED
    }
}
