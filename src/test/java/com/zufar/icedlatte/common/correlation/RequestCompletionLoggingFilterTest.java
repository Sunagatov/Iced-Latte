package com.zufar.icedlatte.common.correlation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.boot.availability.ApplicationAvailabilityBean;
import org.springframework.boot.availability.AvailabilityChangeEvent;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

@ExtendWith(MockitoExtension.class)
@DisplayName("RequestCompletionLoggingFilter unit tests")
@SuppressWarnings("StaticImportCanBeUsed")
class RequestCompletionLoggingFilterTest {

    private final ApplicationAvailabilityBean availability = new ApplicationAvailabilityBean();
    private final RequestCompletionLoggingFilter filter = new RequestCompletionLoggingFilter(availability);

    @Test
    void onlyFirstLocalReadiness503DuringStartupIsAWarning() throws Exception {
        assertThat(logLevel("GET", "/readyz", "192.0.2.1", 503)).isEqualTo(Level.ERROR);
        assertThat(logLevel("POST", "/readyz", "127.0.0.1", 503)).isEqualTo(Level.ERROR);
        assertThat(logLevel("GET", "/livez", "127.0.0.1", 503)).isEqualTo(Level.ERROR);
        assertThat(logLevel("GET", "/api/v1/products", "127.0.0.1", 503)).isEqualTo(Level.ERROR);
        assertThat(logLevel("GET", "/readyz", "127.0.0.1", 500)).isEqualTo(Level.ERROR);
        assertThat(logLevel("GET", "/readyz", "127.0.0.1", 503)).isEqualTo(Level.WARN);
        assertThat(logLevel("GET", "/readyz", "127.0.0.1", 503)).isEqualTo(Level.ERROR);
    }

    @Test
    void readinessFailuresAfterStartupAlwaysAlert() throws Exception {
        availability.onApplicationEvent(new AvailabilityChangeEvent<>(this, ReadinessState.ACCEPTING_TRAFFIC));
        assertThat(logLevel("GET", "/readyz", "127.0.0.1", 503)).isEqualTo(Level.ERROR);
        availability.onApplicationEvent(new AvailabilityChangeEvent<>(this, ReadinessState.REFUSING_TRAFFIC));
        assertThat(logLevel("GET", "/readyz", "127.0.0.1", 503)).isEqualTo(Level.ERROR);
    }

    private Level logLevel(String method, String path, String address, int status) throws Exception {
        var request = new MockHttpServletRequest(method, path);
        request.setRemoteAddr(address);
        var response = new MockHttpServletResponse();
        var logger = (Logger) LoggerFactory.getLogger("http.access");
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try {
            filter.doFilterInternal(request, response, (req, res) -> response.setStatus(status));
            assertThat(response.getStatus()).isEqualTo(status);
            assertThat(events.list).hasSize(1);
            return events.list.getFirst().getLevel();
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }

    @Test
    @DisplayName("shouldNotFilter returns true for OPTIONS requests")
    void shouldNotFilterOptions() {
        MockHttpServletRequest request = new MockHttpServletRequest("OPTIONS", "/api/v1/products");
        assertThat(filter.shouldNotFilter(request)).isTrue();
    }

    @Test
    @DisplayName("shouldNotFilter returns true for actuator paths")
    void shouldNotFilterActuator() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/health");
        assertThat(filter.shouldNotFilter(request)).isTrue();
    }

    @Test
    @DisplayName("shouldNotFilter returns true for api docs paths")
    void shouldNotFilterApiDocs() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/docs/swagger-ui/index.html");
        assertThat(filter.shouldNotFilter(request)).isTrue();
    }

    @Test
    @DisplayName("shouldNotFilter returns true for exact actuator and docs roots")
    void shouldNotFilterExactRoots() {
        assertThat(filter.shouldNotFilter(new MockHttpServletRequest("GET", "/actuator")))
                .isTrue();
        assertThat(filter.shouldNotFilter(new MockHttpServletRequest("GET", "/api/docs")))
                .isTrue();
    }

    @Test
    @DisplayName("shouldNotFilter returns false for regular API paths")
    void shouldNotFilterReturnsFalseForApi() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/products");
        assertThat(filter.shouldNotFilter(request)).isFalse();
    }

    @Test
    @DisplayName("doFilterInternal proceeds through filter chain for 2xx response")
    void doFilterInternalProceedsForSuccess() throws ServletException, IOException {
        ReflectionTestUtils.setField(filter, "slowRequestThresholdMs", 1000L);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/products");
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setStatus(200);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    @DisplayName("doFilterInternal proceeds through filter chain for 4xx response")
    void doFilterInternalProceedsForClientError() throws ServletException, IOException {
        ReflectionTestUtils.setField(filter, "slowRequestThresholdMs", 1000L);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/products");
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setStatus(404);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    @DisplayName("doFilterInternal proceeds through filter chain for 5xx response")
    void doFilterInternalProceedsForServerError() throws ServletException, IOException {
        ReflectionTestUtils.setField(filter, "slowRequestThresholdMs", 1000L);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/products");
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setStatus(500);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    @DisplayName("polling endpoints (brands, sellers) complete filter chain without error")
    void pollingEndpointsCompleteFilterChain() throws ServletException, IOException {
        ReflectionTestUtils.setField(filter, "slowRequestThresholdMs", 1000L);
        FilterChain chain = mock(FilterChain.class);

        for (String path : List.of("/api/v1/products/brands", "/api/v1/products/sellers")) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
            MockHttpServletResponse response = new MockHttpServletResponse();
            response.setStatus(200);

            filter.doFilterInternal(request, response, chain);
        }

        verify(chain, org.mockito.Mockito.times(2)).doFilter(any(), any());
    }
}
