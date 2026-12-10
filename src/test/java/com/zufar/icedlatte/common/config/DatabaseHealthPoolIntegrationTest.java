package com.zufar.icedlatte.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.health.contributor.Status;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

class DatabaseHealthPoolIntegrationTest {
    @Test
    void poolExhaustionFailsHealthBeforeTheProbeDeadlineAndRecoversAfterRelease() throws Exception {
        try (var postgres = new PostgreSQLContainer("postgres:13.11-bullseye")) {
            postgres.start();
            var yaml = new YamlPropertiesFactoryBean();
            yaml.setResources(new ClassPathResource("application.yaml"));
            var properties = yaml.getObject();
            var environment = new MockEnvironment();
            var config = new HikariConfig();
            config.setJdbcUrl(postgres.getJdbcUrl());
            config.setUsername(postgres.getUsername());
            config.setPassword(postgres.getPassword());
            config.setMaximumPoolSize(1);
            config.setConnectionTimeout(Long.parseLong(environment.resolveRequiredPlaceholders(
                    properties.getProperty("spring.datasource.hikari.connection-timeout"))));
            config.setValidationTimeout(Long.parseLong(environment.resolveRequiredPlaceholders(
                    properties.getProperty("spring.datasource.hikari.validation-timeout"))));
            try (var pool = new HikariDataSource(config)) {
                var health = new DatabaseHealthConfiguration().dbHealthIndicator(pool);
                assertThat(health.health().getStatus()).isEqualTo(Status.UP);
                try (var held = pool.getConnection()) {
                    long start = System.nanoTime();
                    assertThat(health.health().getStatus()).isEqualTo(Status.DOWN);
                    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(6));
                    assertThat(held.isClosed()).isFalse();
                }
                assertThat(health.health().getStatus()).isEqualTo(Status.UP);
            }
        }
    }
}
