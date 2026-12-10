package com.zufar.icedlatte.astartup;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import com.zufar.icedlatte.common.monitoring.ReadinessObservationConfiguration;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Warm the real servlet, security and catalog read path before Boot publishes readiness. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "readiness.warmup.enabled", havingValue = "true")
public class ReadinessWarmup implements ApplicationRunner {
    private static final List<String> PATHS =
            List.of("/api/v1/products?page=0&size=1", "/api/v1/products/brands", "/api/v1/products/sellers");
    private final Environment environment;

    @Override
    public void run(ApplicationArguments args) throws Exception {
        int port = environment.getRequiredProperty("local.server.port", Integer.class);
        try (var client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build()) {
            for (String path : PATHS) {
                var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                        .timeout(Duration.ofSeconds(20))
                        .header(ReadinessObservationConfiguration.WARMUP_HEADER, "true")
                        .GET()
                        .build();
                warm(client, request);
            }
        }
        log.info("readiness.warmup.completed: anonymousCatalogRoutes={}", PATHS.size());
    }

    private void warm(HttpClient client, HttpRequest request) throws IOException, InterruptedException {
        // The serving bridge retains traffic while a constrained JVM compiles its first request.
        // Each anonymous GET and the total number of attempts remain bounded.
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                int status = client.send(request, HttpResponse.BodyHandlers.discarding())
                        .statusCode();
                if (status == 200) {
                    return;
                }
                if (status < 500 || attempt == 3) {
                    throw new IllegalStateException(
                            "Readiness warmup failed for " + request.uri().getPath() + " (HTTP " + status + ")");
                }
            } catch (IOException ex) {
                if (attempt == 3) {
                    throw ex;
                }
            }
        }
    }
}
