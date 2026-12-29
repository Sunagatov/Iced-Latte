package com.zufar.icedlatte.payment.service.webhook;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.zufar.icedlatte.payment.entity.StripeWebhookEvent;
import com.zufar.icedlatte.payment.entity.WebhookEventStatus;
import com.zufar.icedlatte.payment.repository.StripeWebhookEventRepository;
import com.zufar.icedlatte.test.config.IntegrationTestBase;

class StripeWebhookEventRecorderIntegrationTest extends IntegrationTestBase {
    private static final String TYPE = "checkout.session.completed";
    private final String id = "evt_test_" + UUID.randomUUID();

    @Autowired
    private StripeWebhookEventRecorder recorder;

    @Autowired
    private StripeWebhookEventRepository events;

    @Test
    void duplicateDoesNotReopenProcessedEvent() {
        assertThat(recorder.tryAcquire(id, TYPE)).isTrue();
        recorder.markProcessed(id);
        var original = events.findById(id).orElseThrow();
        assertThat(recorder.tryAcquire(id, TYPE)).isFalse();
        recorder.markRetryableFailed(id, "late failure");
        var saved = events.findById(id).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(WebhookEventStatus.PROCESSED);
        assertThat(saved.getProcessedAt()).isNotNull().isEqualTo(original.getProcessedAt());
        assertThat(saved.getReceivedAt()).isEqualTo(original.getReceivedAt());
    }

    @Test
    void onlyOneDeliveryCanRetryAFailure() {
        assertThat(recorder.tryAcquire(id, TYPE)).isTrue();
        recorder.markRetryableFailed(id, "x".repeat(2100));
        assertThat(events.findById(id).orElseThrow().getFailureReason()).hasSize(2000);
        assertThat(recorder.tryAcquire(id, "checkout.session.expired")).isFalse();
        assertThat(recorder.tryAcquire(id, TYPE)).isTrue();
        assertThat(recorder.tryAcquire(id, TYPE)).isFalse();
        var saved = events.findById(id).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(WebhookEventStatus.PROCESSING);
        assertThat(saved.getFailureReason()).isNull();
    }

    @Test
    void concurrentRedeliveryAfterCrashRenewsProcessingWindowOnce() throws Exception {
        events.saveAndFlush(new StripeWebhookEvent(
                id, TYPE, WebhookEventStatus.PROCESSING, OffsetDateTime.now().minusMinutes(6), null, null));
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> delivery = () -> {
                start.await();
                return recorder.tryAcquire(id, TYPE);
            };
            var first = executor.submit(delivery);
            var second = executor.submit(delivery);
            start.countDown();
            assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(recorder.tryAcquire(id, TYPE)).isFalse();
    }
}
