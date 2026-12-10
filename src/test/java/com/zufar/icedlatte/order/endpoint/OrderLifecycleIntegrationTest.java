package com.zufar.icedlatte.order.endpoint;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import com.zufar.icedlatte.cart.endpoint.CartEndpoint;
import com.zufar.icedlatte.openapi.dto.OrderStatus;
import com.zufar.icedlatte.order.repository.OrderRepository;
import com.zufar.icedlatte.test.config.AuthenticatedUserIntegrationSupport;

@DisplayName("Order lifecycle integration tests")
class OrderLifecycleIntegrationTest extends AuthenticatedUserIntegrationSupport {

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void refundSnapshotAggregatesCountAndOldestFromTheSameStatement() {
        AuthenticatedUser user = registerAndAuthenticateUser();
        addItemAndCreateOrder(user);
        String id = given(authenticatedJsonSpec(ORDERS_URL, user.accessToken()))
                .get()
                .then()
                .statusCode(HttpStatus.OK.value())
                .extract()
                .jsonPath()
                .getString("content[0].id");
        var status = OrderStatus.REFUND_REQUESTED;
        var before = orderRepository.findRefundBacklogSnapshot(status);
        var timestamp = OffsetDateTime.now(ZoneOffset.UTC).minusDays(10).truncatedTo(ChronoUnit.MICROS);
        jdbcTemplate.update(
                "UPDATE orders SET status = 'REFUND_REQUESTED', updated_at = ? WHERE id = ?",
                timestamp,
                UUID.fromString(id));
        try {
            var pending = orderRepository.findRefundBacklogSnapshot(status);
            assertThat(pending.getPendingCount()).isEqualTo(before.getPendingCount() + 1);
            assertThat(pending.getOldestUpdatedAt()).isNotNull().isBeforeOrEqualTo(timestamp);
        } finally {
            jdbcTemplate.update("UPDATE orders SET status = 'REFUNDED' WHERE id = ?", UUID.fromString(id));
        }
        var after = orderRepository.findRefundBacklogSnapshot(status);
        assertThat(after.getPendingCount()).isEqualTo(before.getPendingCount());
        assertThat(after.getOldestUpdatedAt()).isEqualTo(before.getOldestUpdatedAt());
    }

    private static final String ORDERS_URL = OrderEndpoint.ORDERS_URL;
    private static final String CART_URL = CartEndpoint.CART_URL;
    private static final String PRODUCT_ID = "418499f3-d951-40bf-9414-5cb90ab21ecb";

    @Test
    @DisplayName("Full lifecycle: add to cart → create order → get order → cancel")
    void fullOrderLifecycle() {
        AuthenticatedUser user = registerAndAuthenticateUser();

        // 1. Add item to cart
        given(authenticatedJsonSpec(CART_URL + "/items", user.accessToken()))
                .body("""
                        {"items": [{"productId": "%s", "productQuantity": 2}]}
                        """.formatted(PRODUCT_ID))
                .post()
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("items", hasSize(1));

        // 2. Create order with inline address
        String orderId = given(authenticatedJsonSpec(ORDERS_URL, user.accessToken()))
                .body("""
                        {
                          "recipientName": "John",
                          "recipientSurname": "Doe",
                          "recipientPhone": "+44123456789",
                          "address": {
                            "country": "UK",
                            "city": "London",
                            "line": "221B Baker Street",
                            "postcode": "NW1 6XE"
                          }
                        }
                        """)
                .post()
                .then()
                .statusCode(HttpStatus.CREATED.value())
                .body("id", notNullValue())
                .body("status", equalTo("CREATED"))
                .body("itemsQuantity", equalTo(1))
                .body("items", hasSize(1))
                .body("items[0].productsQuantity", equalTo(2))
                .extract()
                .jsonPath()
                .getString("id");

        // 3. Cart should be cleared
        given(authenticatedJsonSpec(CART_URL, user.accessToken()))
                .get()
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("items", hasSize(0));

        // 4. Get order by ID
        given(authenticatedJsonSpec(ORDERS_URL + "/" + orderId, user.accessToken()))
                .get()
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("id", equalTo(orderId))
                .body("status", equalTo("CREATED"))
                .body("recipientName", equalTo("John"))
                .body("canCancel", equalTo(true))
                .body("canRefund", equalTo(false))
                .body("cancellationDeadline", notNullValue());

        // 5. Cancel the order
        given(authenticatedJsonSpec(ORDERS_URL + "/" + orderId + "/cancel", user.accessToken()))
                .post()
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("status", equalTo("CANCELLED"));

        // 6. Verify order is now CANCELLED
        given(authenticatedJsonSpec(ORDERS_URL + "/" + orderId, user.accessToken()))
                .get()
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("status", equalTo("CANCELLED"))
                .body("canCancel", equalTo(false));

        // 7. Cannot cancel again
        given(authenticatedJsonSpec(ORDERS_URL + "/" + orderId + "/cancel", user.accessToken()))
                .post()
                .then()
                .statusCode(HttpStatus.CONFLICT.value());
    }

    @Test
    @DisplayName("Order appears in paginated history after creation")
    void orderAppearsInHistory() {
        AuthenticatedUser user = registerAndAuthenticateUser();
        addItemAndCreateOrder(user);

        given(authenticatedJsonSpec(ORDERS_URL, user.accessToken()))
                .queryParam("page", 0)
                .queryParam("size", 10)
                .get()
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("content", hasSize(greaterThan(0)))
                .body("totalElements", greaterThan(0))
                .body("page", equalTo(0));
    }

    private void addItemAndCreateOrder(AuthenticatedUser user) {
        given(authenticatedJsonSpec(CART_URL + "/items", user.accessToken()))
                .body("""
                        {"items": [{"productId": "%s", "productQuantity": 1}]}
                        """.formatted(PRODUCT_ID))
                .post()
                .then()
                .statusCode(HttpStatus.OK.value());

        given(authenticatedJsonSpec(ORDERS_URL, user.accessToken()))
                .body("""
                        {
                          "recipientName": "Test",
                          "recipientSurname": "User",
                          "address": {"country":"UK","city":"London","line":"1 Test St","postcode":"E1 1AA"}
                        }
                        """)
                .post()
                .then()
                .statusCode(HttpStatus.CREATED.value());
    }
}
