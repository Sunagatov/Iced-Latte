package com.zufar.icedlatte.common.monitoring;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Component;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;

/** Local job health remains observable even when external check-ins are disabled. */
@Component
@RequiredArgsConstructor
public class JobExecutionMetrics {
    private final MeterRegistry registry;
    private final ConcurrentHashMap<String, State> states = new ConcurrentHashMap<>();

    public void register(String task) {
        if (!task.matches("[a-zA-Z0-9_.-]{1,80}")) {
            throw new IllegalArgumentException("A fixed task name is required");
        }
        states.computeIfAbsent(task, name -> {
            State state = new State();
            Gauge.builder("background.job.last.success.seconds", state.success, AtomicLong::doubleValue)
                    .tag("task", name)
                    .register(registry);
            Gauge.builder("background.job.last.start.seconds", state.started, AtomicLong::doubleValue)
                    .tag("task", name)
                    .register(registry);
            Gauge.builder("background.job.running", state.running, AtomicInteger::doubleValue)
                    .tag("task", name)
                    .register(registry);
            registry.counter("background.job.runs", "task", name, "outcome", "success");
            registry.counter("background.job.runs", "task", name, "outcome", "failure");
            return state;
        });
    }

    public void run(String task, Runnable job) {
        register(task);
        State state = states.get(task);
        state.started.set(registry.config().clock().wallTime() / 1000);
        state.running.incrementAndGet();
        Timer.Sample duration = Timer.start(registry);
        String outcome = "failure";
        try {
            job.run();
            state.success.set(registry.config().clock().wallTime() / 1000);
            outcome = "success";
        } finally {
            state.running.decrementAndGet();
            registry.counter("background.job.runs", "task", task, "outcome", outcome)
                    .increment();
            duration.stop(registry.timer("background.job.duration", "task", task, "outcome", outcome));
        }
    }

    private static final class State {
        private final AtomicLong success = new AtomicLong();
        private final AtomicLong started = new AtomicLong();
        private final AtomicInteger running = new AtomicInteger();
    }
}
