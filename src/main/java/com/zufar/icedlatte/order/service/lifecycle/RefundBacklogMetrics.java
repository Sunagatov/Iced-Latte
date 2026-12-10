package com.zufar.icedlatte.order.service.lifecycle;

import java.time.OffsetDateTime;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Component;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;

/** Read-only backlog snapshots; payment/order identifiers never become metric labels. */
@Component
public class RefundBacklogMetrics {
    private final AtomicLong count = new AtomicLong();
    private final AtomicLong oldest = new AtomicLong();
    private final AtomicLong refreshed = new AtomicLong();
    private final MeterRegistry registry;

    public RefundBacklogMetrics(MeterRegistry registry) {
        this.registry = registry;
        Gauge.builder("order.refunds.pending", count, AtomicLong::doubleValue).register(registry);
        Gauge.builder(
                        "order.refunds.oldest.age.seconds",
                        this,
                        state -> state.oldest.get() == 0
                                ? 0
                                : Math.max(0, registry.config().clock().wallTime() / 1000 - state.oldest.get()))
                .register(registry);
        Gauge.builder("order.refunds.snapshot.seconds", refreshed, AtomicLong::doubleValue)
                .register(registry);
    }

    public void updateSnapshot(long pending, OffsetDateTime oldestUpdatedAt) {
        if (pending < 0 || (pending > 0 && oldestUpdatedAt == null)) {
            throw new IllegalArgumentException("Incomplete refund snapshot");
        }
        oldest.set(pending == 0 ? 0 : oldestUpdatedAt.toEpochSecond());
        count.set(pending);
        refreshed.set(registry.config().clock().wallTime() / 1000);
    }
}
