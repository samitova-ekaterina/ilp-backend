package io.github.samitovaekaterina.ilp.common.web;

import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

/** Gives every request a number in the header X-Request-Id and writes one line about the request to the log. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";

    public static final String MDC_KEY = "http.request.id";

    private static final Logger log = LoggerFactory.getLogger(RequestIdFilter.class);

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // Always our own value: a number sent by the client could put any text into the log.
        String requestId = UUID.randomUUID().toString();
        long startedAt = System.nanoTime();
        MDC.put(MDC_KEY, requestId);
        response.setHeader(HEADER, requestId);
        try {
            chain.doFilter(request, response);
        } finally {
            long nanos = System.nanoTime() - startedAt;
            long millis = nanos / 1_000_000;
            String route = route(request);
            LoggingEventBuilder line = log.atInfo()
                    .addKeyValue("http.request.method", request.getMethod())
                    .addKeyValue("http.route", route)
                    .addKeyValue("http.response.status_code", response.getStatus())
                    .addKeyValue("event.duration", nanos);
            // The number of the user, never the e-mail; a request of a visitor has no user.
            Object userId = request.getAttribute(SignedInUser.REQUEST_ATTRIBUTE);
            if (userId == null) {
                line.log("{} {} -> {} in {} ms", request.getMethod(), route, response.getStatus(), millis);
            } else {
                line.addKeyValue("user.id", userId)
                        .log(
                                "{} {} -> {} in {} ms, user {}",
                                request.getMethod(),
                                route,
                                response.getStatus(),
                                millis,
                                userId);
            }
            // Tomcat reuses threads: without this the next request would start with the old number.
            MDC.remove(MDC_KEY);
        }
    }

    // The route template, never the raw path: a path can carry personal data typed by the client.
    private static String route(HttpServletRequest request) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return (pattern == null || "/**".equals(pattern)) ? "unmatched" : pattern.toString();
    }
}
