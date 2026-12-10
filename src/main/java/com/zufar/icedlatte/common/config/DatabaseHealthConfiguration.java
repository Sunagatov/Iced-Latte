package com.zufar.icedlatte.common.config;

import javax.sql.DataSource;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The default JDBC indicator calls isValid(0), allowing an unbounded network wait. */
@Configuration(proxyBeanMethods = false)
public class DatabaseHealthConfiguration {
    @Bean
    @ConditionalOnProperty(name = "management.health.db.enabled", havingValue = "true", matchIfMissing = true)
    public HealthIndicator dbHealthIndicator(DataSource dataSource) {
        return () -> {
            // Acquisition is independently bounded by Hikari's connection-timeout.
            try (var connection = dataSource.getConnection()) {
                return connection.isValid(2)
                        ? Health.up().build()
                        : Health.down()
                                .withDetail("reason", "validation-failed")
                                .build();
            } catch (Exception ex) {
                return Health.down()
                        .withDetail("reason", "connection-unavailable")
                        .build();
            }
        };
    }
}
