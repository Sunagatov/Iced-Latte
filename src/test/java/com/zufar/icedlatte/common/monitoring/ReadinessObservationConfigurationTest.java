package com.zufar.icedlatte.common.monitoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.micrometer.observation.Observation;

class ReadinessObservationConfigurationTest {
    @Test
    void excludesOnlyMarkedLoopbackReadsBeforeTrafficIsAccepted() {
        var availability = mock(ApplicationAvailability.class);
        when(availability.getReadinessState()).thenReturn(ReadinessState.REFUSING_TRAFFIC);
        var predicate = new ReadinessObservationConfiguration().readinessWarmupObservationPredicate(availability);
        var request = new MockHttpServletRequest("GET", "/api/v1/products");
        request.setRemoteAddr("127.0.0.1");
        var context = new ServerRequestObservationContext(request, new MockHttpServletResponse());
        assertThat(predicate.test("http.server.requests", context)).isTrue();
        request.addHeader(ReadinessObservationConfiguration.WARMUP_HEADER, "true");
        assertThat(predicate.test("http.server.requests", context)).isFalse();
        request.setRemoteAddr("172.18.0.2");
        assertThat(predicate.test("http.server.requests", context)).isTrue();
        request.setRemoteAddr("127.0.0.1");
        when(availability.getReadinessState()).thenReturn(ReadinessState.ACCEPTING_TRAFFIC);
        assertThat(predicate.test("http.server.requests", context)).isTrue();
        assertThat(predicate.test("other", context)).isTrue();
        assertThat(predicate.test("http.server.requests", new Observation.Context()))
                .isTrue();
    }
}
