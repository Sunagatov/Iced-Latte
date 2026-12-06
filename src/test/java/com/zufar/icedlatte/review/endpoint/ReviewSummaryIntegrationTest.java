package com.zufar.icedlatte.review.endpoint;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.zufar.icedlatte.product.entity.ProductInfo;
import com.zufar.icedlatte.product.repository.ProductInfoRepository;
import com.zufar.icedlatte.test.config.AuthenticatedUserIntegrationSupport;

/** Real review API, scheduler, LangChain4j, database and product cache. Paid calls require explicit opt-in. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "ai.enabled=true",
            "ai.review-summary.debounce-delay=PT1S",
            "ai.review-summary.max-retry-attempts=0"
        })
class ReviewSummaryIntegrationTest extends AuthenticatedUserIntegrationSupport {
    private static final boolean LIVE = "true".equals(System.getenv("ICED_LATTE_LIVE_AI_TEST"));
    private static final String REVIEW = "The coffee has a smooth finish and a pleasant aroma.";
    private static final String MOCK_SUMMARY = "Customers enjoy the smooth coffee and pleasant aroma.";
    private static final AtomicInteger SUMMARY_CALLS = new AtomicInteger();
    private static final HttpServer PROVIDER = mockProvider();

    @Autowired
    ProductInfoRepository products;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper mapper;

    @DynamicPropertySource
    static void configureProvider(DynamicPropertyRegistry properties) {
        if (LIVE
                && (System.getenv("ICED_LATTE_LIVE_AI_KEY") == null
                        || System.getenv("ICED_LATTE_LIVE_AI_KEY").isBlank())) {
            throw new IllegalStateException("Explicit live test credential required");
        }
        properties.add("ai.api-key", () -> LIVE ? System.getenv("ICED_LATTE_LIVE_AI_KEY") : "local-test-only");
        properties.add("ai.base-url", () -> LIVE ? "https://api.openai.com/v1" : mockBaseUrl());
        properties.add("ai.model-name", () -> "gpt-6-luna");
    }

    @AfterAll
    static void stopProvider() {
        PROVIDER.stop(0);
    }

    @Test
    void reviewCommitRegeneratesSummaryInvalidatesCacheAndClearsAfterLastDeletion() throws Exception {
        var product = new ProductInfo();
        product.setName("Synthetic summary test coffee");
        product.setDescription("Disposable integration-test product.");
        product.setPrice(BigDecimal.TEN);
        product.setQuantity(10);
        product.setWeight(250);
        product.setLength(10);
        product.setWidth(10);
        product.setHeight(10);
        product.setPopularityScore(1);
        product.setSoldProductsCount(1);
        product.setActive(true);
        product.setAverageRating(BigDecimal.ZERO);
        product.setReviewsCount(0);
        product.setBrandName("Test brand");
        product.setSellerName("Test seller");
        product.setOriginCountry("Test country");
        product.setAiSummary("Previous summary awaiting regeneration");
        UUID productId = products.saveAndFlush(product).getId();
        // Warm the actual product cache before asynchronous regeneration.
        assertThat(publicSummary(productId)).isEqualTo("Previous summary awaiting regeneration");
        var user = registerAndAuthenticateUser();
        String reviewId = given(authenticatedJsonSpec("/api/v1/products", user.accessToken()))
                .body(Map.of("text", REVIEW, "rating", 5))
                .post("/{productId}/reviews", productId)
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getString("productReviewId");

        String summary = awaitGeneratedSummary(productId);
        assertThat(summary).startsWith("Customers");
        assertThat(summary).isNotEqualTo("Previous summary awaiting regeneration");
        assertThat(publicSummary(productId)).isEqualTo(summary);
        if (!LIVE) {
            assertThat(summary).isEqualTo(MOCK_SUMMARY);
            assertThat(SUMMARY_CALLS.get()).isEqualTo(1);
        } else {
            assertBrowserShowsSummary(productId, summary);
        }

        given(authenticatedJsonSpec("/api/v1/products", user.accessToken()))
                .delete("/{productId}/reviews/{reviewId}", productId, reviewId)
                .then()
                .statusCode(200);
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (storedSummary(productId) != null && System.nanoTime() < deadline) Thread.sleep(100);
        assertThat(storedSummary(productId)).isNull();
        assertThat(publicSummary(productId)).isNull();
        if (!LIVE) assertThat(SUMMARY_CALLS.get()).isEqualTo(1);
    }

    private String awaitGeneratedSummary(UUID productId) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(LIVE ? 60 : 20).toNanos();
        while (System.nanoTime() < deadline) {
            String summary = storedSummary(productId);
            if (summary != null && summary.startsWith("Customers")) return summary;
            Thread.sleep(100);
        }
        throw new AssertionError("Summary was not generated within the bounded test window");
    }

    private String storedSummary(UUID productId) {
        return jdbc.queryForObject("SELECT ai_summary FROM product WHERE id=?", String.class, productId);
    }

    private String publicSummary(UUID productId) {
        return given(jsonSpec("/api/v1/products"))
                .get("/{productId}", productId)
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getString("aiSummary");
    }

    private static String mockBaseUrl() {
        return "http://127.0.0.1:" + PROVIDER.getAddress().getPort() + "/v1";
    }

    private static HttpServer mockProvider() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/v1/chat/completions", exchange -> {
                String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                boolean summary = request.contains("product review analyst");
                if (summary) SUMMARY_CALLS.incrementAndGet();
                byte[] response =
                        ("{\"choices\":[{\"index\":0,\"finish_reason\":\"stop\",\"message\":{\"role\":\"assistant\",\"content\":\""
                                        + (summary ? MOCK_SUMMARY : "OK") + "\"}}]}")
                                .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);
                exchange.getResponseBody().write(response);
                exchange.close();
            });
            server.start();
            return server;
        } catch (Exception error) {
            throw new IllegalStateException("Local mock provider could not start", error);
        }
    }

    private void assertBrowserShowsSummary(UUID productId, String summary) throws Exception {
        Path frontend = Path.of(System.getenv().getOrDefault("ICED_LATTE_FRONTEND_SOURCE", "../Iced-Latte-Frontend"))
                .toAbsolutePath()
                .normalize();
        Path output = Path.of("target/review-summary-browser").toAbsolutePath();
        Files.createDirectories(output);
        Path generatedTypes = frontend.resolve("next-env.d.ts");
        byte[] originalTypes = Files.readAllBytes(generatedTypes);
        int frontendPort;
        try (var socket = new ServerSocket(0)) {
            frontendPort = socket.getLocalPort();
        }
        String url = "http://127.0.0.1:" + frontendPort;
        var builder = new ProcessBuilder(
                "node",
                "node_modules/next/dist/bin/next",
                "dev",
                "--hostname",
                "127.0.0.1",
                "--port",
                Integer.toString(frontendPort));
        builder.directory(frontend.toFile())
                .redirectErrorStream(true)
                .redirectOutput(output.resolve("next.log").toFile());
        builder.environment().remove("ICED_LATTE_LIVE_AI_KEY");
        builder.environment().remove("OPENAI_API_KEY");
        builder.environment().remove("SPRING_AI_OPENAI_API_KEY");
        builder.environment()
                .putAll(Map.of(
                        "INTERNAL_API_URL",
                        "http://127.0.0.1:" + port + "/api/v1",
                        "NEXT_PUBLIC_API_URL",
                        "http://127.0.0.1:" + port + "/api/v1",
                        "NEXT_PUBLIC_FRONTEND_URL",
                        url,
                        "NEXT_PUBLIC_AI_ENABLED",
                        "true",
                        "NEXT_PUBLIC_SENTRY_DSN",
                        "",
                        "NEXT_PUBLIC_STRIPE_ENABLED",
                        "false"));
        Process server = builder.start();
        // The paid provider can use an operator proxy; local readiness must stay on loopback.
        try (var http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .proxy(ProxySelector.of(null))
                .build()) {
            long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
            boolean ready = false;
            while (System.nanoTime() < deadline && server.isAlive()) {
                try {
                    if (http.send(
                                            HttpRequest.newBuilder(URI.create(url + "/signin"))
                                                    .timeout(Duration.ofSeconds(3))
                                                    .build(),
                                            HttpResponse.BodyHandlers.discarding())
                                    .statusCode()
                            == 200) {
                        ready = true;
                        break;
                    }
                } catch (Exception ignored) {
                    Thread.sleep(200);
                }
            }
            assertThat(ready)
                    .as("Local frontend ready; see target/review-summary-browser/next.log")
                    .isTrue();
            var browserBuilder = new ProcessBuilder("node", "e2e/review-summary.real.mjs")
                    .directory(frontend.toFile())
                    .redirectErrorStream(true)
                    .redirectOutput(output.resolve("browser.log").toFile());
            browserBuilder.environment().remove("ICED_LATTE_LIVE_AI_KEY");
            browserBuilder.environment().remove("OPENAI_API_KEY");
            browserBuilder.environment().remove("SPRING_AI_OPENAI_API_KEY");
            Process browser = browserBuilder.start();
            try {
                try (var stdin = browser.outputWriter(StandardCharsets.UTF_8)) {
                    stdin.write(mapper.writeValueAsString(Map.of(
                            "url", url + "/product/" + productId, "summary", summary, "output", output.toString())));
                }
                assertThat(browser.waitFor(60, TimeUnit.SECONDS))
                        .as("Summary browser check completed")
                        .isTrue();
                assertThat(browser.exitValue())
                        .as("Generated summary visible; see target/review-summary-browser/browser.log")
                        .isZero();
            } finally {
                browser.destroyForcibly();
            }
        } finally {
            server.descendants().forEach(ProcessHandle::destroy);
            server.destroyForcibly();
            server.waitFor(10, TimeUnit.SECONDS);
            Files.write(generatedTypes, originalTypes);
        }
    }
}
