package com.zufar.icedlatte.security.config;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.web.filter.OncePerRequestFilter;

/** Keep Spring's default CSRF checks for browser credentials and cross-site submissions. */
final class StatelessApiCsrfFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // The frontend proxy authenticates with explicit bearer headers. Check the raw
        // header too so even a cookie the servlet container cannot parse stays protected.
        if (request.getHeader(HttpHeaders.COOKIE) == null
                && request.getCookies() == null
                && isStatelessClient(request)) {
            CsrfFilter.skipRequest(request);
        }
        chain.doFilter(request, response);
    }

    private static boolean isStatelessClient(HttpServletRequest request) {
        String site = request.getHeader("Sec-Fetch-Site");
        if (site != null) {
            return "same-origin".equals(site);
        }
        return request.getHeader(HttpHeaders.ORIGIN) == null;
    }
}
