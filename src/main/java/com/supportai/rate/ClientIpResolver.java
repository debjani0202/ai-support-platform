package com.supportai.rate;

import com.supportai.security.ProxyAuthenticationFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Resolves the client IP address from the HTTP servlet request.
 * When proxy authentication is enabled (app.proxy.secret configured),
 * uses X-Real-Client-IP strictly after successful proxy authentication.
 * Falls back to direct TCP peer address when proxy auth is disabled (local dev/tests)
 * or when proxy verification fails.
 * Validates IP address syntax without performing DNS lookups.
 */
@Component
public class ClientIpResolver {

    private static final int MAX_IP_LENGTH = 45; // Maximum length of an IPv6 string

    private final boolean proxyAuthEnabled;
    private final boolean forwardHeadersEnabled;
    private final Pattern trustedProxyPattern;

    public ClientIpResolver(
            @Value("${server.forward-headers-strategy:none}") String forwardStrategy,
            @Value("${server.tomcat.remoteip.trusted-proxies:}") String trustedProxyRegex
    ) {
        this(forwardStrategy, trustedProxyRegex, "");
    }

    @Autowired
    public ClientIpResolver(
            @Value("${server.forward-headers-strategy:none}") String forwardStrategy,
            @Value("${server.tomcat.remoteip.trusted-proxies:}") String trustedProxyRegex,
            @Value("${app.proxy.secret:}") String proxySecret
    ) {
        this.proxyAuthEnabled = proxySecret != null && !proxySecret.trim().isEmpty();

        boolean enabled = "native".equalsIgnoreCase(forwardStrategy) || "framework".equalsIgnoreCase(forwardStrategy);
        this.forwardHeadersEnabled = enabled && trustedProxyRegex != null && !trustedProxyRegex.isBlank();
        this.trustedProxyPattern = this.forwardHeadersEnabled ? Pattern.compile(trustedProxyRegex.trim()) : null;
    }

    public boolean isProxyAuthEnabled() {
        return proxyAuthEnabled;
    }

    public String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return "0.0.0.0";
        }

        String remoteAddr = request.getRemoteAddr();
        if (remoteAddr == null || remoteAddr.isBlank()) {
            remoteAddr = "0.0.0.0";
        }

        // Branch 1: Proxy authentication is enabled in this environment (Production)
        if (proxyAuthEnabled) {
            Boolean isAuthenticated = (Boolean) request.getAttribute(ProxyAuthenticationFilter.PROXY_AUTHENTICATED_ATTR);
            if (Boolean.TRUE.equals(isAuthenticated)) {
                String realClientIp = request.getHeader("X-Real-Client-IP");
                if (realClientIp != null && !realClientIp.isBlank()) {
                    String sanitized = sanitizeIp(realClientIp.trim());
                    if (isValidIpAddress(sanitized)) {
                        return sanitized;
                    }
                }
            }
            // If proxy authentication was not successful, or X-Real-Client-IP is missing/invalid,
            // fall back to direct remoteAddr to avoid trusting spoofed client headers
            return sanitizeIp(remoteAddr);
        }

        // Branch 2: Proxy authentication disabled (Local dev / existing tests fallback)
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
                String sanitized = sanitizeIp(candidate);
                if (isValidIpAddress(sanitized)) {
                    return sanitized;
                }
            }
        }

        String firstSanitized = sanitizeIp(parts[0].trim());
        return isValidIpAddress(firstSanitized) ? firstSanitized : sanitizeIp(remoteAddr);
    }

    /**
     * Validates that the input string is a valid IPv4 or IPv6 address without DNS lookups.
     */
    public static boolean isValidIpAddress(String ip) {
        if (ip == null || ip.isBlank() || ip.length() > MAX_IP_LENGTH) {
            return false;
        }
        return isValidIpv4(ip) || isValidIpv6(ip);
    }

    private static boolean isValidIpv4(String ip) {
        String[] parts = ip.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        for (String part : parts) {
            if (part.isEmpty() || part.length() > 3) {
                return false;
            }
            for (int i = 0; i < part.length(); i++) {
                char c = part.charAt(i);
                if (c < '0' || c > '9') {
                    return false;
                }
            }
            if (part.length() > 1 && part.startsWith("0")) {
                return false;
            }
            try {
                int val = Integer.parseInt(part);
                if (val < 0 || val > 255) {
                    return false;
                }
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return true;
    }

    private static boolean isValidIpv6(String ip) {
        if (!ip.contains(":")) {
            return false;
        }
        if (ip.contains(":::")) {
            return false;
        }
        int doubleColonIndex = ip.indexOf("::");
        if (doubleColonIndex != -1 && ip.indexOf("::", doubleColonIndex + 2) != -1) {
            return false; // More than one "::"
        }
        if (ip.startsWith(":") && !ip.startsWith("::")) {
            return false;
        }
        if (ip.endsWith(":") && !ip.endsWith("::")) {
            return false;
        }
        String[] parts = ip.split(":", -1);
        if (doubleColonIndex == -1 && parts.length != 8) {
            return false;
        }
        if (doubleColonIndex != -1 && parts.length > 8) {
            return false;
        }
        for (String part : parts) {
            if (part.isEmpty()) {
                continue; // Allowed for "::" expansion
            }
            if (part.length() > 4) {
                return false;
            }
            for (int i = 0; i < part.length(); i++) {
                char c = part.charAt(i);
                boolean isHex = (c >= '0' && c <= '9') ||
                        (c >= 'a' && c <= 'f') ||
                        (c >= 'A' && c <= 'F');
                if (!isHex) {
                    return false;
                }
            }
        }
        return true;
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
