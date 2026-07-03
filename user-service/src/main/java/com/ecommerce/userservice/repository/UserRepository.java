package com.ecommerce.userservice.repository;

import com.ecommerce.userservice.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * User Repository — Spring Data JPA with custom JPQL queries.
 *
 * INTERVIEW TALKING POINT — Repository Design:
 * - Spring Data auto-generates boilerplate (findById, save, delete, etc.)
 * - Custom queries use JPQL (not native SQL) for portability across DB vendors
 * - @Modifying + @Query for bulk updates avoids loading entities into memory
 * - Fetch JOIN prevents N+1 query problem when loading user with roles
 *
 * N+1 Problem Example:
 *   BAD:  findById() → then roles are lazy-loaded with N additional queries
 *   GOOD: findByEmailWithRoles() uses JOIN FETCH → single query
 */
@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    Optional<User> findByUsername(String username);

    boolean existsByEmail(String email);

    boolean existsByUsername(String username);

    /**
     * JOIN FETCH on roles prevents N+1 problem.
     * Used during authentication where roles are needed immediately.
     */
    @Query("SELECT u FROM User u LEFT JOIN FETCH u.roles WHERE u.email = :email")
    Optional<User> findByEmailWithRoles(@Param("email") String email);

    /**
     * Bulk update for failed login — avoids loading the entity.
     * INTERVIEW: When to use bulk update vs entity update?
     * - Bulk update: @Modifying, skips entity lifecycle, more efficient for simple field changes
     * - Entity update: saves full entity, triggers @PreUpdate, @Version increment (optimistic lock)
     */
    @Modifying
    @Query("UPDATE User u SET u.failedLoginAttempts = u.failedLoginAttempts + 1 " +
           "WHERE u.userId = :userId")
    int incrementFailedLoginAttempts(@Param("userId") Long userId);

    @Modifying
    @Query("UPDATE User u SET u.failedLoginAttempts = 0, u.accountStatus = 'ACTIVE' " +
           "WHERE u.userId = :userId")
    int unlockAccount(@Param("userId") Long userId);
}
