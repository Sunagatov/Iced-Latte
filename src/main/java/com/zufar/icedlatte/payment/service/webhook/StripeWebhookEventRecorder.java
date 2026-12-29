package com.zufar.icedlatte.payment.service.webhook;

import java.time.OffsetDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.zufar.icedlatte.payment.entity.WebhookEventStatus;
import com.zufar.icedlatte.payment.repository.StripeWebhookEventRepository;

import lombok.RequiredArgsConstructor;

/** Commit each delivery claim and outcome independently of the webhook business transaction. */
@Service
@RequiredArgsConstructor
public class StripeWebhookEventRecorder {

    private final StripeWebhookEventRepository repository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean tryAcquire(String eventId, String eventType) {
        return repository.claimDelivery(eventId, eventType) == 1;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markProcessed(String eventId) {
        repository.findByIdForUpdate(eventId).ifPresent(e -> {
            e.setStatus(WebhookEventStatus.PROCESSED);
            e.setProcessedAt(OffsetDateTime.now());
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markRetryableFailed(String eventId, String reason) {
        repository.findByIdForUpdate(eventId).ifPresent(e -> {
            if (e.getStatus() == WebhookEventStatus.PROCESSED) {
                return;
            }
            e.setStatus(WebhookEventStatus.RETRYABLE_FAILED);
            e.setFailureReason(reason != null ? reason.substring(0, Math.min(reason.length(), 2000)) : null);
        });
    }
}
