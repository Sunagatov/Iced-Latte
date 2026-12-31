package com.zufar.icedlatte.security.signin.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.zufar.icedlatte.security.signin.entity.LoginAttemptEntity;

public interface LoginAttemptRepository extends JpaRepository<LoginAttemptEntity, UUID> {

    Optional<LoginAttemptEntity> findByUserEmail(String userEmail);

    @Query(value = """
                    INSERT INTO login_attempts (id, user_email, attempts, is_user_locked, last_modified)
                    SELECT gen_random_uuid(), :email, 1, false, :now
                    WHERE EXISTS (SELECT 1 FROM user_details WHERE email = :email)
                    ON CONFLICT (user_email) DO UPDATE
                    SET attempts = login_attempts.attempts + 1,
                        last_modified = EXCLUDED.last_modified
                    RETURNING attempts
                    """, nativeQuery = true)
    List<Integer> recordFailedAttempt(@Param("email") String userEmail, @Param("now") Instant now);

    /**
     * Locks the user and sets an expiration datetime for the lock.
     *
     * @param userEmail The email of the user.
     * @param expirationDatetime The expiration time for the lock.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("UPDATE LoginAttemptEntity la " + "SET la.isUserLocked = true, la.expirationDatetime = :expiration "
            + "WHERE la.userEmail = :email")
    int setUserLockedStatusAndExpiration(
            @Param("email") String userEmail, @Param("expiration") Instant expirationDatetime);

    // Return only locks this transaction actually released, including after a concurrent renewal.
    @Query(value = """
                    UPDATE login_attempts
                    SET attempts = 0, is_user_locked = false, expiration_datetime = NULL,
                        last_modified = CURRENT_TIMESTAMP
                    WHERE is_user_locked AND expiration_datetime <= CURRENT_TIMESTAMP
                    RETURNING user_email
                    """, nativeQuery = true)
    List<String> releaseExpiredLocks();
}
