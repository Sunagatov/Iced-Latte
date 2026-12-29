package com.zufar.icedlatte.payment.repository;

import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.zufar.icedlatte.payment.entity.StripeWebhookEvent;

@SuppressWarnings("unused") // Spring Data generates implementations for repository methods.
public interface StripeWebhookEventRepository extends JpaRepository<StripeWebhookEvent, String> {

    // An assigned Stripe ID makes JpaRepository.save merge existing events, including completed ones.
    @Modifying
    @Query(value = """
            INSERT INTO stripe_webhook_events AS event (stripe_event_id, event_type, status, received_at)
            VALUES (:eventId, :eventType, 'PROCESSING', CURRENT_TIMESTAMP)
            ON CONFLICT (stripe_event_id) DO UPDATE
            SET status = 'PROCESSING', received_at = EXCLUDED.received_at, failure_reason = NULL
            WHERE event.event_type = EXCLUDED.event_type
              AND (event.status = 'RETRYABLE_FAILED'
                OR (event.status = 'PROCESSING' AND event.received_at < CURRENT_TIMESTAMP - INTERVAL '5 minutes'))
            """, nativeQuery = true)
    int claimDelivery(@Param("eventId") String eventId, @Param("eventType") String eventType);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select event from StripeWebhookEvent event where event.stripeEventId = :eventId")
    Optional<StripeWebhookEvent> findByIdForUpdate(@Param("eventId") String eventId);
}
