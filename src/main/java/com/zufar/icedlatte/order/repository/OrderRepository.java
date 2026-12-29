package com.zufar.icedlatte.order.repository;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import com.zufar.icedlatte.openapi.dto.OrderStatus;
import com.zufar.icedlatte.order.entity.Order;

@Repository
@SuppressWarnings("unused") // Spring Data generates implementations for repository methods.
public interface OrderRepository extends JpaRepository<Order, UUID>, JpaSpecificationExecutor<Order> {

    @Query("select o from Order o left join fetch o.items where o.id = :id")
    Optional<Order> findByIdWithItems(UUID id);

    boolean existsByIdAndUserIdAndStatus(UUID id, UUID userId, OrderStatus status);

    Optional<Order> findByIdempotencyKeyAndUserId(String idempotencyKey, UUID userId);

    Optional<Order> findByStripePaymentIntentId(String stripePaymentIntentId);

    @Query("select count(o) as pendingCount, min(o.updatedAt) as oldestUpdatedAt from Order o where o.status = :status")
    RefundBacklogSnapshot findRefundBacklogSnapshot(OrderStatus status);

    interface RefundBacklogSnapshot {
        long getPendingCount();

        OffsetDateTime getOldestUpdatedAt();
    }
}
