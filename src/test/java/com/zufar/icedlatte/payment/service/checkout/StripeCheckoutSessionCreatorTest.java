package com.zufar.icedlatte.payment.service.checkout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.zufar.icedlatte.order.api.OrderSnapshot;
import com.zufar.icedlatte.order.api.OrderSnapshot.OrderItemSnapshot;
import com.zufar.icedlatte.payment.config.StripeProperties;
import com.zufar.icedlatte.payment.converter.StripeSessionLineItemListConverter;
import com.zufar.icedlatte.payment.dto.CheckoutPreparation;

class StripeCheckoutSessionCreatorTest {
    private final StripeProperties properties = new StripeProperties(false, "", "", "usd", List.of());
    private final StripeSessionLineItemListConverter converter = new StripeSessionLineItemListConverter(properties);

    @Test
    void differentDatabaseRowOrdersGiveIdenticalStripeLineItems() {
        var rows = List.of(
                new OrderItemSnapshot("Coffee", BigDecimal.TEN, 2),
                new OrderItemSnapshot("Coffee", BigDecimal.ONE, 1),
                new OrderItemSnapshot("Coffee", BigDecimal.TEN, 1),
                new OrderItemSnapshot("Tea", BigDecimal.TEN, 1));

        var original = converter.toLineItems(rows);
        assertThat(original).hasSize(rows.size()).containsExactlyElementsOf(converter.toLineItems(rows.reversed()));
    }

    @Test
    void staleOrUndatedAttemptsCannotCreateAnotherSession() {
        var gateway = mock(StripeSessionGateway.class);
        var creator = new StripeCheckoutSessionCreator(converter, properties, gateway);
        var order = mock(OrderSnapshot.class);

        for (OffsetDateTime created :
                new OffsetDateTime[] {null, OffsetDateTime.now().minusMinutes(32)}) {
            var prepared = new CheckoutPreparation(order, null, created);
            assertThatThrownBy(() -> creator.create(prepared, "test@example.invalid"))
                    .isInstanceOfSatisfying(
                            ResponseStatusException.class,
                            error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        }
        verifyNoInteractions(gateway);
    }
}
