package com.smartbacklog.api;

import com.smartbacklog.model.RunMeta;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** One id per request in MDC, the response header, {@code meta.requestId} and any ProblemDetail (SDD §11.2). */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE) // first, so every log line and every response carries the id
public class RequestIdFilter extends OncePerRequestFilter {

    static final String HEADER = "X-Request-Id";

    // A caller-supplied id goes into logs and headers, so anything that could forge a log line or header is replaced.
    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var incoming = request.getHeader(HEADER);
        var id = incoming != null && VALID.matcher(incoming).matches()
                ? incoming
                : UUID.randomUUID().toString();
        MDC.put(RunMeta.MDC_REQUEST_ID, id);
        // Set before the chain runs: a committed error response can no longer take headers.
        response.setHeader(HEADER, id);
        try {
            chain.doFilter(request, response);
        } finally {
            // A pooled thread would otherwise carry this id into the next request's logs.
            MDC.remove(RunMeta.MDC_REQUEST_ID);
        }
    }
}
