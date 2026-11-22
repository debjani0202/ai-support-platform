package com.supportai.rate;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Resolves the client IP address from the HTTP servlet request.
 * Disables forwarded-header processing by default until an explicit, verified trusted proxy regex is configured.
 * Sanitizes and normalizes IP strings to prevent oversized attacker payloads.
 */
@Component
public class ClientIpResolver {

    private static final int MAX_IP_LENGTH = 45; // Maximum length of an IPv6 string

    private final boolean forwardHeadersEnabled;
    private final Pattern trustedProxyPattern;

    public ClientIpResolver(
            @Value("${server.forward-headers-strategy:none}") String forwardStrategy,
            @Value("${server.tomcat.remoteip.trusted-proxies:}") String trustedProxyRegex
    ) {
        boolean enabled = "native".equalsIgnoreCase(forwardStrategy) || "framework".equalsIgnoreCase(forwardStrategy);
        this.forwardHeadersEnabled = enabled && trustedProxyRegex != null && !trustedProxyRegex.isBlank();
        this.trustedProxyPattern = this.forwardHeadersEnabled ? Pattern.compile(trustedProxyRegex.trim()) : null;
    }

    public String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return "0.0.0.0";
        }

        String remoteAddr = request.getRemoteAddr();
        if (remoteAddr == null || remoteAddr.isBlank()) {
            remoteAddr = "0.0.0.0";
        }

        // If forwarded headers are disabled or no trusted proxy is configured, use direct TCP peer address
        if (!forwardHeadersEnabled || trustedProxyPattern == null) {
            return sanitizeIp(remoteAddr);
        }

        // Only process X-Forwarded-For if the direct TCP peer matches the trusted proxy pattern
        if (!trustedProxyPattern.matcher(remoteAddr).matches()) {
            return sanitizeIp(remoteAddr);
        }

        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor == null || forwardedFor.isBlank()) {
            return sanitizeIp(remoteAddr);
        }

        // Parse comma-separated list and find the client IP
        String[] parts = forwardedFor.split(",");
        for (int i = parts.length - 1; i >= 0; i--) {
            String candidate = parts[i].trim();
            if (!candidate.isBlank() && !trustedProxyPattern.matcher(candidate).matches()) {
                return sanitizeIp(candidate);
            }
        }

        return sanitizeIp(parts[0].trim());
    }

    private String sanitizeIp(String rawIp) {
        if (rawIp == null) {
            return "0.0.0.0";
        }
        String trimmed = rawIp.trim();
        // Remove port if present (e.g. 192.168.1.1:8080 or [::1]:8080)
        if (trimmed.startsWith("[") && trimmed.contains("]:")) {
            trimmed = trimmed.substring(1, trimmed.indexOf("]:"));
        } else if (trimmed.contains(":") && trimmed.indexOf(':') == trimmed.lastIndexOf(':')) {
            // IPv4 with port
            int colonIdx = trimmed.indexOf(':');
            trimmed = trimmed.substring(0, colonIdx);
        }

        if (trimmed.length() > MAX_IP_LENGTH) {
            trimmed = trimmed.substring(0, MAX_IP_LENGTH);
        }
        return trimmed.isEmpty() ? "0.0.0.0" : trimmed;
    }
}
