package com.supportai.rate;

import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Security filter enforcing endpoint-specific rate limiting and abuse prevention.
 * Registered in the Spring Security filter chain after OAuth2 token authentication.
 * Enforces dual-tier limits on AI endpoints and IP-based limits on authentication endpoints.
 */
public class RateLimitingFilter extends OncePerRequestFilter {

    private final RateLimitRegistry ipRateLimitRegistry;
    private final RateLimitRegistry userRateLimitRegistry;
    private final ClientIpResolver clientIpResolver;
    private final ObjectMapper objectMapper;

    private final int loginLimit;
    private final int registerLimit;
    private final int forgotPasswordLimit;
    private final int aiClassifyUserLimit;
    private final int aiClassifyIpLimit;
    private final int aiPriorityUserLimit;
    private final int aiPriorityIpLimit;
    private final long windowNanos;

    public RateLimitingFilter(
            @Qualifier("ipRateLimitRegistry") RateLimitRegistry ipRateLimitRegistry,
            @Qualifier("userRateLimitRegistry") RateLimitRegistry userRateLimitRegistry,
            ClientIpResolver clientIpResolver,
            ObjectMapper objectMapper,
            @Value("${app.security.rate-limit.endpoints.login.limit:10}") int loginLimit,
            @Value("${app.security.rate-limit.endpoints.register.limit:5}") int registerLimit,
            @Value("${app.security.rate-limit.endpoints.forgot-password.limit:5}") int forgotPasswordLimit,
            @Value("${app.security.rate-limit.endpoints.ai-classify.user-limit:20}") int aiClassifyUserLimit,
            @Value("${app.security.rate-limit.endpoints.ai-classify.ip-limit:60}") int aiClassifyIpLimit,
            @Value("${app.security.rate-limit.endpoints.ai-priority.user-limit:20}") int aiPriorityUserLimit,
            @Value("${app.security.rate-limit.endpoints.ai-priority.ip-limit:60}") int aiPriorityIpLimit,
            @Value("${app.security.rate-limit.window-duration-seconds:60}") long windowSeconds
    ) {
        this.ipRateLimitRegistry = ipRateLimitRegistry;
        this.userRateLimitRegistry = userRateLimitRegistry;
        this.clientIpResolver = clientIpResolver;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.loginLimit = loginLimit;
        this.registerLimit = registerLimit;
        this.forgotPasswordLimit = forgotPasswordLimit;
        this.aiClassifyUserLimit = aiClassifyUserLimit;
        this.aiClassifyIpLimit = aiClassifyIpLimit;
        this.aiPriorityUserLimit = aiPriorityUserLimit;
        this.aiPriorityIpLimit = aiPriorityIpLimit;
        this.windowNanos = Duration.ofSeconds(windowSeconds).toNanos();
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        String path = request.getRequestURI();
        String method = request.getMethod();

        if (!"POST".equalsIgnoreCase(method)) {
            filterChain.doFilter(request, response);
            return;
        }

        // Endpoint 1: POST /api/auth/login
        if ("/api/auth/login".equals(path)) {
            handleIpLimitedEndpoint(request, response, filterChain, loginLimit);
            return;
        }

        // Endpoint 2: POST /api/auth/register
        if ("/api/auth/register".equals(path)) {
            handleIpLimitedEndpoint(request, response, filterChain, registerLimit);
            return;
        }

        // Endpoint 3: POST /api/auth/forgot-password
        if ("/api/auth/forgot-password".equals(path)) {
            handleIpLimitedEndpoint(request, response, filterChain, forgotPasswordLimit);
            return;
        }

        // Endpoint 4: POST /api/ai/classify
        if ("/api/ai/classify".equals(path)) {
            handleAiEndpoint(request, response, filterChain, aiClassifyUserLimit, aiClassifyIpLimit);
            return;
        }

        // Endpoint 5: POST /api/ai/suggest-priority
        if ("/api/ai/suggest-priority".equals(path)) {
            handleAiEndpoint(request, response, filterChain, aiPriorityUserLimit, aiPriorityIpLimit);
            return;
        }

        // All other paths pass through unthrottled
        filterChain.doFilter(request, response);
    }

    private void handleIpLimitedEndpoint(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain,
            int limit
    ) throws ServletException, IOException {
        String clientIp = clientIpResolver.resolveClientIp(request);
        String key = "IP:" + clientIp;

        RateLimitResult result = ipRateLimitRegistry.processKey(key, limit, windowNanos);
        if (!result.isAllowed()) {
            sendErrorResponse(response, HttpStatus.TOO_MANY_REQUESTS, "Too many requests. Please try again later.",
                    request.getRequestURI(), result.retryAfterSeconds());
            return;
        }

        filterChain.doFilter(request, response);
    }

    private void handleAiEndpoint(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain,
            int userLimit,
            int ipLimit
    ) throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        // Safe rejection: AI endpoints require a validated JWT principal with numeric user ID
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            sendErrorResponse(response, HttpStatus.UNAUTHORIZED, "Full authentication is required to access this resource",
                    request.getRequestURI(), 0L);
            return;
        }

        String userId = extractNumericUserId(auth);
        if (userId == null) {
            sendErrorResponse(response, HttpStatus.UNAUTHORIZED, "Full authentication is required to access this resource",
                    request.getRequestURI(), 0L);
            return;
        }

        // Tier 1: User rate limit
        RateLimitResult userResult = userRateLimitRegistry.processKey("USER:" + userId, userLimit, windowNanos);
        if (!userResult.isAllowed()) {
            sendErrorResponse(response, HttpStatus.TOO_MANY_REQUESTS, "User rate limit exceeded. Please try again later.",
                    request.getRequestURI(), userResult.retryAfterSeconds());
            return;
        }

        // Tier 2: IP rate limit safeguard
        String clientIp = clientIpResolver.resolveClientIp(request);
        RateLimitResult ipResult = ipRateLimitRegistry.processKey("IP:" + clientIp, ipLimit, windowNanos);
        if (!ipResult.isAllowed()) {
            sendErrorResponse(response, HttpStatus.TOO_MANY_REQUESTS, "IP rate limit exceeded. Please try again later.",
                    request.getRequestURI(), ipResult.retryAfterSeconds());
            return;
        }

        filterChain.doFilter(request, response);
    }

    private String extractNumericUserId(Authentication auth) {
        if (auth instanceof JwtAuthenticationToken jwtToken) {
            String subject = jwtToken.getToken().getSubject();
            if (subject != null && subject.matches("^[1-9]\\d*$")) {
                return subject;
            }
        }
        String name = auth.getName();
        if (name != null && name.matches("^[1-9]\\d*$")) {
            return name;
        }
        return null;
    }

    private void sendErrorResponse(
            HttpServletResponse response,
            HttpStatus status,
            String message,
            String path,
            long retryAfterSeconds
    ) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        if (status == HttpStatus.TOO_MANY_REQUESTS && retryAfterSeconds > 0) {
            response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
        }

        Map<String, Object> errorMap = new LinkedHashMap<>();
        errorMap.put("timestamp", LocalDateTime.now().toString());
        errorMap.put("status", status.value());
        errorMap.put("error", status.getReasonPhrase());
        errorMap.put("message", message);
        errorMap.put("path", path);

        response.getWriter().write(objectMapper.writeValueAsString(errorMap));
    }
}
