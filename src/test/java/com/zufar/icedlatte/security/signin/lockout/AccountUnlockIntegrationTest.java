package com.zufar.icedlatte.security.signin.lockout;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.zufar.icedlatte.security.signin.repository.LoginAttemptRepository;
import com.zufar.icedlatte.test.config.AuthenticatedUserIntegrationSupport;
import com.zufar.icedlatte.user.api.UserAccessControlApi;

class AccountUnlockIntegrationTest extends AuthenticatedUserIntegrationSupport {

    @Autowired
    private LoginAttemptService service;

    @Autowired
    private LoginAttemptRepository attempts;

    @Autowired
    private UserAccessControlApi accounts;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @Transactional
    void onlyExpiredLocksAreReleasedAndASecondSweepFindsNothing() {
        String expired = registerAndAuthenticateUser().email();
        String renewed = registerAndAuthenticateUser().email();
        Instant now = Instant.now();
        lock(expired, now.minus(1, ChronoUnit.HOURS));
        lock(renewed, now.plus(1, ChronoUnit.HOURS));

        service.unlockExpiredAccounts();

        assertThat(isUnlocked(expired)).isTrue();
        var reset = attempts.findByUserEmail(expired).orElseThrow();
        assertThat(reset.getAttempts()).isZero();
        assertThat(reset.getExpirationDatetime()).isNull();
        assertThat(reset.getIsUserLocked()).isFalse();
        assertThat(isUnlocked(renewed)).isFalse();
        var active = attempts.findByUserEmail(renewed).orElseThrow();
        assertThat(active.getIsUserLocked()).isTrue();
        assertThat(active.getAttempts()).isPositive();
        assertThat(attempts.releaseExpiredLocks()).isEmpty();
    }

    private void lock(String email, Instant expires) {
        service.recordFailure(email);
        assertThat(attempts.setUserLockedStatusAndExpiration(email, expires)).isOne();
        assertThat(accounts.lockAccount(email)).isOne();
    }

    private Boolean isUnlocked(String email) {
        return jdbc.queryForObject("SELECT account_non_locked FROM user_details WHERE email = ?", Boolean.class, email);
    }
}
