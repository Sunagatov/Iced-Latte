package com.zufar.icedlatte.order.service.lifecycle;

import java.time.OffsetDateTime;
import java.util.List;

import jakarta.annotation.PostConstruct;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.zufar.icedlatte.common.monitoring.SentryJobMonitor;
import com.zufar.icedlatte.openapi.dto.OrderStatus;
import com.zufar.icedlatte.order.entity.Order;
import com.zufar.icedlatte.order.exception.InvalidOrderStateTransitionException;
import com.zufar.icedlatte.order.repository.OrderRepository;
import com.zufar.icedlatte.order.specification.OrderSpecifications;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "order.maintenance.enabled", havingValue = "true", matchIfMissing = true)
public class OrderMaintenanceJob {

    private static final String EXPIRATION_MONITOR_SLUG = "order-expiration-job";
    private static final String REFUND_MONITOR_SLUG = "order-refund-monitor-job";

    private final OrderRepository orderRepository;
    private final RefundBacklogMetrics refundBacklogMetrics;
    private final OrderStatusTransitioner orderStatusTransitioner;
    private final SentryJobMonitor sentryJobMonitor;
    private final PlatformTransactionManager transactionManager;

    @Value("${order.expiration-check-interval-ms:3600000}")
    private long expirationCheckIntervalMs;

    @Value("${order.refund-monitor-interval-ms:3600000}")
    private long refundMonitorIntervalMs;

    @Value("${order.maintenance.batch-size:100}")
    private int batchSize;

    @PostConstruct
    void registerJobMetrics() {
        sentryJobMonitor.register(EXPIRATION_MONITOR_SLUG);
        sentryJobMonitor.register(REFUND_MONITOR_SLUG);
    }

    @Scheduled(fixedDelayString = "${order.expiration-check-interval-ms:3600000}")
    public void expireUnpaidOrders() {
        sentryJobMonitor.run(
                EXPIRATION_MONITOR_SLUG,
                sentryJobMonitor.fixedDelayConfig(expirationCheckIntervalMs),
                () -> transactionTemplate(false).executeWithoutResult(_ -> expireUnpaidOrdersInternal()));
    }

    void expireUnpaidOrdersInternal() {
        OffsetDateTime cutoff = OffsetDateTime.now().minusHours(24);
        Specification<Order> spec = Specification.where(OrderSpecifications.hasStatusIn(List.of(OrderStatus.CREATED)))
                .and((root, _, cb) -> cb.lessThan(root.get("createdAt"), cutoff));

        List<Order> expired =
                orderRepository.findAll(spec, PageRequest.of(0, batchSize)).getContent();
        for (Order order : expired) {
            try {
                orderStatusTransitioner.expireUnpaid(order.getId(), "Unpaid order expired");
                log.info("order.expired: orderId={}", order.getId());
            } catch (InvalidOrderStateTransitionException ex) {
                log.info("order.expiration.skipped: orderId={} reason={}", order.getId(), ex.getMessage());
            }
        }
        if (!expired.isEmpty()) {
            log.info("order.expiration.completed: count={}", expired.size());
        }
    }

    @Scheduled(fixedDelayString = "${order.refund-monitor-interval-ms:3600000}")
    public void checkStuckRefunds() {
        sentryJobMonitor.run(
                REFUND_MONITOR_SLUG,
                sentryJobMonitor.fixedDelayConfig(refundMonitorIntervalMs),
                () -> transactionTemplate(true).executeWithoutResult(_ -> checkStuckRefundsInternal()));
    }

    void checkStuckRefundsInternal() {
        // One statement keeps count and age on the same database snapshot during refund callbacks.
        var snapshot = orderRepository.findRefundBacklogSnapshot(OrderStatus.REFUND_REQUESTED);
        long pendingCount = snapshot.getPendingCount();
        OffsetDateTime oldest = snapshot.getOldestUpdatedAt();
        if (pendingCount > 0 && oldest == null) {
            // Keep the prior snapshot stale so monitoring can detect incomplete data.
            log.warn("order.refund.snapshot.incomplete: pendingCount={}", pendingCount);
            throw new DataRetrievalFailureException("Incomplete refund snapshot");
        }
        refundBacklogMetrics.updateSnapshot(pendingCount, oldest);
        if (oldest != null && oldest.isBefore(OffsetDateTime.now().minusHours(4))) {
            log.warn("order.refund.stuck.total: pendingCount={}, oldestUpdatedAt={}", pendingCount, oldest);
        }
    }

    private TransactionTemplate transactionTemplate(boolean readOnly) {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.setReadOnly(readOnly);
        return transactionTemplate;
    }
}
