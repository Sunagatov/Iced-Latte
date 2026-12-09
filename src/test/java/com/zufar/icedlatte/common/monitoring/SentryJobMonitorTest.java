package com.zufar.icedlatte.common.monitoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import io.sentry.MonitorScheduleUnit;

@DisplayName("SentryJobMonitor unit tests")
class SentryJobMonitorTest {

    @Test
    @DisplayName("runs job when Sentry is disabled")
    void runsJobWhenSentryDisabled() {
        SentryJobMonitor monitor = new SentryJobMonitor(new com.zufar.icedlatte.common.monitoring.JobExecutionMetrics(
                new io.micrometer.core.instrument.simple.SimpleMeterRegistry()));
        ReflectionTestUtils.setField(monitor, "sentryEnabled", false);
        AtomicBoolean executed = new AtomicBoolean(false);

        monitor.run("test-job", monitor.fixedDelayConfig(60_000), () -> executed.set(true));

        assertThat(executed).isTrue();
    }

    @Test
    @DisplayName("propagates job failures when Sentry is disabled")
    void propagatesJobFailuresWhenSentryDisabled() {
        SentryJobMonitor monitor = new SentryJobMonitor(new com.zufar.icedlatte.common.monitoring.JobExecutionMetrics(
                new io.micrometer.core.instrument.simple.SimpleMeterRegistry()));
        ReflectionTestUtils.setField(monitor, "sentryEnabled", false);
        RuntimeException exception = new RuntimeException("job failed");

        assertThatThrownBy(() -> monitor.run("test-job", monitor.fixedDelayConfig(60_000), () -> {
                    throw exception;
                }))
                .isSameAs(exception);
    }

    @Test
    @DisplayName("converts Spring six-field cron to Sentry five-field crontab")
    void convertsSpringCronToSentryCrontab() {
        SentryJobMonitor monitor = new SentryJobMonitor(new com.zufar.icedlatte.common.monitoring.JobExecutionMetrics(
                new io.micrometer.core.instrument.simple.SimpleMeterRegistry()));

        assertThat(monitor.toSentryCrontab("0 0/5 * * * *")).isEqualTo("0/5 * * * *");
        assertThat(monitor.toSentryCrontab("*/10 * * * * *")).isEqualTo("*/10 * * * * *");
    }

    @Test
    @DisplayName("trims surrounding whitespace from cron expressions before returning them")
    void trimsSurroundingWhitespaceFromCronExpressions() {
        SentryJobMonitor monitor = new SentryJobMonitor(new com.zufar.icedlatte.common.monitoring.JobExecutionMetrics(
                new io.micrometer.core.instrument.simple.SimpleMeterRegistry()));

        assertThat(monitor.toSentryCrontab("  */10 * * * * *  ")).isEqualTo("*/10 * * * * *");
        assertThat(monitor.toSentryCrontab("  0 0/5 * * * *  ")).isEqualTo("0/5 * * * *");
    }

    @Test
    @DisplayName("builds fixed-delay monitor config in minutes")
    void buildsFixedDelayMonitorConfig() {
        SentryJobMonitor monitor = new SentryJobMonitor(new com.zufar.icedlatte.common.monitoring.JobExecutionMetrics(
                new io.micrometer.core.instrument.simple.SimpleMeterRegistry()));

        var config = monitor.fixedDelayConfig(3_600_000);

        assertThat(config.getSchedule().getValue()).isEqualTo("60");
        assertThat(config.getSchedule().getUnit()).isEqualTo(MonitorScheduleUnit.MINUTE.apiName());
        assertThat(config.getCheckinMargin()).isEqualTo(15L);
    }

    @Test
    @DisplayName("keeps a minimum check-in margin for short fixed-delay jobs")
    void keepsMinimumCheckinMarginForShortFixedDelayJobs() {
        SentryJobMonitor monitor = new SentryJobMonitor(new com.zufar.icedlatte.common.monitoring.JobExecutionMetrics(
                new io.micrometer.core.instrument.simple.SimpleMeterRegistry()));

        var config = monitor.fixedDelayConfig(5_000);

        assertThat(config.getCheckinMargin()).isEqualTo(5L);
    }
}
