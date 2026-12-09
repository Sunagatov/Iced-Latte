package com.zufar.icedlatte.common.monitoring;

import static org.assertj.core.api.Assertions.*;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.instrument.simple.SimpleConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class JobExecutionMetricsTest {
    @Test
    void publishesNeverRunAndKeepsLastSuccessAfterFailure() {
        MockClock clock = new MockClock();
        clock.add(Duration.ofMinutes(20));
        var registry = new SimpleMeterRegistry(SimpleConfig.DEFAULT, clock);
        var jobs = new JobExecutionMetrics(registry);
        jobs.register("refund-monitor");
        assertThat(registry.get("background.job.last.success.seconds").gauge().value())
                .isZero();
        jobs.run("refund-monitor", () -> {
            assertThat(registry.get("background.job.running").gauge().value()).isEqualTo(1);
            clock.add(Duration.ofSeconds(2));
        });
        double success =
                registry.get("background.job.last.success.seconds").gauge().value();
        clock.add(Duration.ofMinutes(1));
        assertThatThrownBy(() -> jobs.run("refund-monitor", () -> {
                    throw new IllegalStateException("synthetic failure");
                }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(registry.get("background.job.last.success.seconds").gauge().value())
                .isEqualTo(success);
        assertThat(registry.get("background.job.running").gauge().value()).isZero();
        assertThat(registry.get("background.job.runs")
                        .tag("outcome", "failure")
                        .counter()
                        .count())
                .isEqualTo(1);
        assertThat(registry.get("background.job.duration")
                        .tag("outcome", "success")
                        .timer()
                        .count())
                .isEqualTo(1);
        assertThatThrownBy(() -> jobs.register("private/id")).isInstanceOf(IllegalArgumentException.class);
    }
}
