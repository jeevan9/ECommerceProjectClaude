package com.ecommerce.common.filter;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.UUID;

/**
 * Correlation ID Filter — attaches a unique request ID to every request.
 *
 * INTERVIEW TALKING POINT:
 * - Distributed tracing requires correlation IDs to link logs across services
 * - MDC (Mapped Diagnostic Context) injects the ID into every log line automatically
 * - The ID is also returned in the response header so clients can reference it
 * - In production, this would integrate with Zipkin/Jaeger via Spring Cloud Sleuth/Micrometer
 *
 * Design alternatives:
 * 1. Spring Cloud Sleuth + Zipkin (automatic, but heavier)
 * 2. OpenTelemetry SDK (vendor-neutral, preferred for new systems)
 * 3. Manual header propagation (our approach — simple and controllable)
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter implements Filter {

    public static final String CORRELATION_ID_HEADER = "X-Correlation-ID";
    public static final String CORRELATION_ID_MDC_KEY = "correlationId";
    public static final String REQUEST_ID_MDC_KEY = "requestId";

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        // Accept correlation ID from upstream (e.g. API Gateway) or generate a new one
        String correlationId = httpRequest.getHeader(CORRELATION_ID_HEADER);
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        }

        String requestId = UUID.randomUUID().toString();

        MDC.put(CORRELATION_ID_MDC_KEY, correlationId);
        MDC.put(REQUEST_ID_MDC_KEY, requestId);

        // Propagate to response so clients can reference it
        httpResponse.setHeader(CORRELATION_ID_HEADER, correlationId);

        log.debug("Request started: {} {} correlationId={}",
                httpRequest.getMethod(), httpRequest.getRequestURI(), correlationId);

        try {
            chain.doFilter(request, response);
        } finally {
            log.debug("Request completed: {} {} status={} correlationId={}",
                    httpRequest.getMethod(), httpRequest.getRequestURI(),
                    httpResponse.getStatus(), correlationId);
            MDC.clear();
        }
    }
}
