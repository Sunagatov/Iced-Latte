package com.zufar.icedlatte.payment.converter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Component;

import com.stripe.param.checkout.SessionCreateParams;
import com.zufar.icedlatte.order.api.OrderSnapshot.OrderItemSnapshot;
import com.zufar.icedlatte.payment.config.StripeProperties;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
@SuppressWarnings("unused") // Spring injects this converter into checkout services.
public class StripeSessionLineItemListConverter {

    private final StripeProperties stripeProperties;

    public List<SessionCreateParams.LineItem> toLineItems(List<OrderItemSnapshot> items) {
        // Fetch joins may return the same rows in a different order on recovery.
        return items.stream()
                .sorted(Comparator.comparing(OrderItemSnapshot::productName)
                        .thenComparing(OrderItemSnapshot::productPrice)
                        .thenComparingInt(OrderItemSnapshot::productsQuantity))
                .map(this::toLineItem)
                .toList();
    }

    private SessionCreateParams.LineItem toLineItem(OrderItemSnapshot item) {
        return SessionCreateParams.LineItem.builder()
                .setQuantity((long) item.productsQuantity())
                .setPriceData(SessionCreateParams.LineItem.PriceData.builder()
                        .setCurrency(stripeProperties.currency())
                        .setUnitAmount(toStripeUnitAmount(item.productPrice()))
                        .setProductData(SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                .setName(item.productName())
                                .build())
                        .build())
                .build();
    }

    private Long toStripeUnitAmount(final BigDecimal price) {
        return price.multiply(BigDecimal.valueOf(100))
                .setScale(0, RoundingMode.UNNECESSARY)
                .longValueExact();
    }
}
