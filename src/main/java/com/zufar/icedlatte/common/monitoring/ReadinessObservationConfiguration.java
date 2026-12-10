package com.zufar.icedlatte.common.monitoring;

import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.ServerRequestObservationContext;

import io.micrometer.observation.ObservationPredicate;

/** Startup's internal reads must not distort customer HTTP latency or error metrics. */
@Configuration(proxyBeanMethods = false)
public class ReadinessObservationConfiguration {
    public static final String WARMUP_HEADER = "X-Iced-Latte-Readiness-Warmup";

    @Bean
    ObservationPredicate readinessWarmupObservationPredicate(ApplicationAvailability availability) {
        return (name, context) -> {
            if (!"http.server.requests".equals(name)
                    || !(context instanceof ServerRequestObservationContext serverContext)
                    || availability.getReadinessState() != ReadinessState.REFUSING_TRAFFIC) {
                return true;
            }
            var request = serverContext.getCarrier();
            return request == null
                    || !"127.0.0.1".equals(request.getRemoteAddr())
                    || !"true".equals(request.getHeader(WARMUP_HEADER));
        };
    }
}
