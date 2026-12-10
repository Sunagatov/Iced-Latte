package com.zufar.icedlatte.astartup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.mock.env.MockEnvironment;

import com.sun.net.httpserver.HttpServer;

class ReadinessWarmupTest {
    @Test
    void warmsAnonymousRealHttpReadPathsWithoutFollowingRedirects() throws Exception {
        var requests = new ArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            assertThat(exchange.getRequestHeaders().getFirst("Authorization")).isNull();
            assertThat(exchange.getRequestHeaders().getFirst("X-Iced-Latte-Readiness-Warmup"))
                    .isEqualTo("true");
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI());
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try {
            runner(server).run(new DefaultApplicationArguments());
            assertThat(requests)
                    .containsExactly(
                            "GET /api/v1/products?page=0&size=1",
                            "GET /api/v1/products/brands",
                            "GET /api/v1/products/sellers");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void failedOrRedirectedWarmupPreventsStartupCompletion() throws Exception {
        for (int status : List.of(302, 401, 503)) {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                exchange.getResponseHeaders().set("Location", "/another-path");
                exchange.sendResponseHeaders(status, -1);
                exchange.close();
            });
            server.start();
            try {
                var warmup = runner(server);
                var arguments = new DefaultApplicationArguments();
                assertThatThrownBy(() -> warmup.run(arguments))
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("HTTP " + status);
            } finally {
                server.stop(0);
            }
        }
    }

    @Test
    void transientServerFailureIsRetriedBeforeReadiness() throws Exception {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.sendResponseHeaders(calls.incrementAndGet() == 1 ? 503 : 200, -1);
            exchange.close();
        });
        server.start();
        try {
            runner(server).run(new DefaultApplicationArguments());
            assertThat(calls.get()).isEqualTo(4);
        } finally {
            server.stop(0);
        }
    }

    private ReadinessWarmup runner(HttpServer server) {
        return new ReadinessWarmup(new MockEnvironment()
                .withProperty(
                        "local.server.port",
                        Integer.toString(server.getAddress().getPort())));
    }
}
