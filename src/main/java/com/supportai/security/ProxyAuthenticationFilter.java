package com.supportai.security;

import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Security filter enforcing shared-secret reverse proxy authentication.
 * Verifies that requests to production application API endpoints originate from the
 * authorized Cloudflare Pages proxy before trusting downstream client identity headers.
 * Protects the public Render service against direct, unproxied ingress.
 */
public class ProxyAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(ProxyAuthenticationFilter.class);

    public static final String PROXY_AUTHENTICATED_ATTR = "com.supportai.security.PROXY_AUTHENTICATED";
    public static final String PROXY_SECRET_HEADER = "X-Proxy-Secret";

    private static final Set<String> EXEMPT_HEALTH_PATHS = Set.of(
            "/api/health",
            "/actuator/health"
    );

    private final String proxySecret;
    private final boolean proxyAuthEnabled;
    private final ObjectMapper objectMapper;

    public ProxyAuthenticationFilter(String proxySecret, ObjectMapper objectMapper) {
        this.proxySecret = proxySecret != null ? proxySecret.trim() : "";
        this.proxyAuthEnabled = !this.proxySecret.isEmpty();
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    public boolean isProxyAuthEnabled() {
        return proxyAuthEnabled;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        // If proxy authentication is not configured (e.g. local dev / tests), pass through
        if (!proxyAuthEnabled) {
            filterChain.doFilter(request, response);
            return;
        }

        // 1. CORS Preflight exemption: Browsers do not send custom headers on OPTIONS preflight
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        // 2. Health check exemption: Render's internal health monitor calls the health probe directly
        String path = request.getRequestURI();
        if (EXEMPT_HEALTH_PATHS.contains(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        // 3. Shared-secret header verification
        String incomingSecret = request.getHeader(PROXY_SECRET_HEADER);
        if (incomingSecret == null || incomingSecret.isBlank()) {
            log.warn("Proxy authentication failed: Missing {} header on path {}", PROXY_SECRET_HEADER, path);
            sendForbiddenResponse(request, response);
            return;
        }

        // Constant-time comparison to prevent timing attacks; never log secret values
        byte[] expectedBytes = proxySecret.getBytes(StandardCharsets.UTF_8);
        byte[] incomingBytes = incomingSecret.getBytes(StandardCharsets.UTF_8);

        if (!MessageDigest.isEqual(expectedBytes, incomingBytes)) {
            log.warn("Proxy authentication failed: Invalid {} header on path {}", PROXY_SECRET_HEADER, path);
            sendForbiddenResponse(request, response);
            return;
        }

        // Mark request as securely authenticated by the trusted proxy
        request.setAttribute(PROXY_AUTHENTICATED_ATTR, Boolean.TRUE);
        filterChain.doFilter(request, response);
    }

    private void sendForbiddenResponse(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        Map<String, Object> errorBody = new LinkedHashMap<>();
        errorBody.put("timestamp", LocalDateTime.now().toString());
        errorBody.put("status", HttpStatus.FORBIDDEN.value());
        errorBody.put("error", HttpStatus.FORBIDDEN.getReasonPhrase());
        errorBody.put("message", "Access denied");
        errorBody.put("path", request.getRequestURI());

        response.getWriter().write(objectMapper.writeValueAsString(errorBody));
    }
}
