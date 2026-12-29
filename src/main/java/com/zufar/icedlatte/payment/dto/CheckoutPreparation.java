package com.zufar.icedlatte.payment.dto;

import java.time.OffsetDateTime;

import org.jspecify.annotations.Nullable;

import com.zufar.icedlatte.order.api.OrderSnapshot;

/** Both first submission and recovery use the persisted order and payment creation time. */
public record CheckoutPreparation(
        OrderSnapshot order,
        @Nullable String providerSessionId,
        @Nullable OffsetDateTime createdAt) {}
