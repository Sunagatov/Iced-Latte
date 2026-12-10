package com.zufar.icedlatte.order.service.lifecycle;

import static org.assertj.core.api.Assertions.*;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.instrument.simple.SimpleConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class RefundBacklogMetricsTest {
    @Test
    void ageAdvancesBetweenScansAndAnEmptySnapshotClearsTheBacklog() {
        MockClock clock = new MockClock();
        clock.add(Duration.ofHours(5));
        var registry = new SimpleMeterRegistry(SimpleConfig.DEFAULT, clock);
        var metrics = new RefundBacklogMetrics(registry);
        OffsetDateTime oldest =
                OffsetDateTime.ofInstant(Instant.ofEpochSecond(clock.wallTime() / 1000 - 7200), ZoneOffset.UTC);
        metrics.updateSnapshot(151, oldest);
        assertThat(registry.get("order.refunds.pending").gauge().value()).isEqualTo(151);
        clock.add(Duration.ofMinutes(1));
        assertThat(registry.get("order.refunds.oldest.age.seconds").gauge().value())
                .isEqualTo(7260);
        assertThatThrownBy(() -> metrics.updateSnapshot(2, null)).isInstanceOf(IllegalArgumentException.class);
        assertThat(registry.get("order.refunds.pending").gauge().value()).isEqualTo(151);
        metrics.updateSnapshot(0, null);
        assertThat(registry.get("order.refunds.pending").gauge().value()).isZero();
        assertThat(registry.get("order.refunds.oldest.age.seconds").gauge().value())
                .isZero();
        assertThat(registry.getMeters())
                .allSatisfy(meter -> assertThat(meter.getId().getTags()).isEmpty());
    }
}
