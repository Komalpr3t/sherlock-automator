package com.sherlock.automator.security;

import com.sherlock.automator.audit.AuditEventType;
import com.sherlock.automator.audit.AuditService;
import com.sherlock.automator.configuration.SherlockProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

@Component
public class WebhookAuthFilter extends OncePerRequestFilter {

    private final SherlockProperties properties;
    private final AuditService auditService;

    public WebhookAuthFilter(SherlockProperties properties, AuditService auditService) {
        this.properties = properties;
        this.auditService = auditService;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String correlationId = request.getHeader("X-Correlation-Id");
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString().substring(0, 8);
        }
        MDC.put("correlationId", correlationId);
        response.setHeader("X-Correlation-Id", correlationId);
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");

        try {
            String path = request.getRequestURI();
            String method = request.getMethod();

            if (isWebhookPath(path) && "POST".equalsIgnoreCase(method)) {
                String expectedToken = properties.getSecurity().getWebhookToken();
                if (expectedToken != null && !expectedToken.isBlank()) {
                    String provided = extractToken(request);
                    if (!constantTimeEquals(expectedToken, provided)) {
                        auditService.record(AuditEventType.SECURITY_REJECTED, "webhook-caller", null,
                                null, null, "POST " + path, "DENIED", "Invalid or missing webhook token");
                        rejectUnauthorized(response, "Unauthorized webhook caller");
                        return;
                    }
                }
            } else if (isPrivilegedMutation(path, method)) {
                String expectedAdminToken = properties.getSecurity().getAdminToken();
                if (expectedAdminToken != null && !expectedAdminToken.isBlank()) {
                    String provided = extractToken(request);
                    if (!constantTimeEquals(expectedAdminToken, provided)) {
                        auditService.record(AuditEventType.SECURITY_REJECTED, "api-caller", null,
                                null, null, method + " " + path, "DENIED", "Invalid or missing admin token");
                        rejectUnauthorized(response, "Unauthorized operator action");
                        return;
                    }
                }
            }

            filterChain.doFilter(request, response);
        } finally {
            MDC.clear();
        }
    }

    private boolean isWebhookPath(String path) {
        return "/api/v1/alerts/webhook".equals(path) || "/alert".equals(path);
    }

    private boolean isPrivilegedMutation(String path, String method) {
        if (!"POST".equalsIgnoreCase(method) && !"PUT".equalsIgnoreCase(method) && !"DELETE".equalsIgnoreCase(method)) {
            return false;
        }
        return path.startsWith("/api/v1/incidents/");
    }

    private String extractToken(HttpServletRequest request) {
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return authHeader.substring(7).trim();
        }
        String customHeader = request.getHeader("X-Sherlock-Token");
        return customHeader != null ? customHeader.trim() : "";
    }

    private boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8)
        );
    }

    private void rejectUnauthorized(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"status\":401,\"error\":\"Unauthorized\",\"message\":\"" + message + "\"}");
    }
}
