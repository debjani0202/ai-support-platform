package com.supportai.rate;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RateLimitingFilterTest {

    private RateLimitRegistry ipRegistry;
    private RateLimitRegistry userRegistry;
    private ClientIpResolver ipResolver;
    private RateLimitingFilter filter;
    private FilterChain filterChain;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        NanoTicker ticker = NanoTicker.SYSTEM;
        long windowNanos = Duration.ofSeconds(60).toNanos();

        ipRegistry = new RateLimitRegistry(100, windowNanos, ticker, null, null);
        userRegistry = new RateLimitRegistry(100, windowNanos, ticker, null, null);
        ipResolver = new ClientIpResolver("none", "");

        filter = new RateLimitingFilter(
                ipRegistry,
                userRegistry,
                ipResolver,
                objectMapper,
                10, // login
                5,  // register
                5,  // forgot-password
                20, // ai classify user
                60, // ai classify ip
                20, // ai priority user
                60, // ai priority ip
                60  // window seconds
        );

        filterChain = mock(FilterChain.class);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Non-matching endpoints and methods bypass rate limiting completely")
    void testNonMatchingEndpointsBypassFilter() throws ServletException, IOException {
        // GET request to /api/auth/login
        MockHttpServletRequest getRequest = new MockHttpServletRequest("GET", "/api/auth/login");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(getRequest, response, filterChain);
        verify(filterChain, times(1)).doFilter(getRequest, response);
        assertEquals(HttpStatus.OK.value(), response.getStatus());

        // POST request to unrelated endpoint
        MockHttpServletRequest postTicket = new MockHttpServletRequest("POST", "/api/tickets");
        filter.doFilter(postTicket, response, filterChain);
        verify(filterChain, times(1)).doFilter(postTicket, response);
    }

    @Test
    @DisplayName("POST /api/auth/login enforces 10 requests per minute and returns HTTP 429 with Retry-After")
    void testLoginEndpointRateLimiting() throws ServletException, IOException {
        String clientIp = "192.168.1.10";

        for (int i = 1; i <= 10; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
            request.setRemoteAddr(clientIp);
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, filterChain);
            assertEquals(HttpStatus.OK.value(), response.getStatus(), "Request " + i + " must succeed");
        }

        // 11th request exceeds limit of 10
        MockHttpServletRequest request11 = new MockHttpServletRequest("POST", "/api/auth/login");
        request11.setRemoteAddr(clientIp);
        MockHttpServletResponse response11 = new MockHttpServletResponse();

        filter.doFilter(request11, response11, filterChain);

        assertEquals(HttpStatus.TOO_MANY_REQUESTS.value(), response11.getStatus());
        assertNotNull(response11.getHeader(HttpHeaders.RETRY_AFTER));
        assertTrue(response11.getContentAsString().contains("Too many requests"));
    }

    @Test
    @DisplayName("AI endpoints reject unauthenticated requests with HTTP 401 without falling back to IP")
    void testAiEndpointRejectsUnauthenticated() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/ai/classify");
        request.setRemoteAddr("10.0.0.5");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        assertEquals(HttpStatus.UNAUTHORIZED.value(), response.getStatus());
        assertTrue(response.getContentAsString().contains("Full authentication is required"));
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("AI endpoints reject non-numeric JWT principal with HTTP 401")
    void testAiEndpointRejectsNonNumericPrincipal() throws ServletException, IOException {
        Jwt jwt = createMockJwt("alice"); // non-numeric subject
        JwtAuthenticationToken auth = new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        SecurityContextHolder.getContext().setAuthentication(auth);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/ai/classify");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        assertEquals(HttpStatus.UNAUTHORIZED.value(), response.getStatus());
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("AI endpoints enforce user quota on valid authenticated requests")
    void testAiEndpointEnforcesUserQuota() throws ServletException, IOException {
        Jwt jwt = createMockJwt("42"); // numeric subject
        JwtAuthenticationToken auth = new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        SecurityContextHolder.getContext().setAuthentication(auth);

        // Limit is 20 requests/minute for user
        for (int i = 1; i <= 20; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/ai/classify");
            request.setRemoteAddr("192.168.1." + i); // varying IPs
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, filterChain);
            assertEquals(HttpStatus.OK.value(), response.getStatus(), "Request " + i + " must pass");
        }

        // 21st request by same user (even from different IP) must be throttled
        MockHttpServletRequest request21 = new MockHttpServletRequest("POST", "/api/ai/classify");
        request21.setRemoteAddr("192.168.1.99");
        MockHttpServletResponse response21 = new MockHttpServletResponse();

        filter.doFilter(request21, response21, filterChain);

        assertEquals(HttpStatus.TOO_MANY_REQUESTS.value(), response21.getStatus());
        assertTrue(response21.getContentAsString().contains("User rate limit exceeded"));
    }

    @Test
    @DisplayName("Authenticated proxy clients from different real IPs have independent rate limit buckets")
    void testIndependentRateLimitsForDistinctProxyClientIps() throws ServletException, IOException {
        ClientIpResolver proxyAwareResolver = new ClientIpResolver("none", "", "proxy-secret-123");
        RateLimitingFilter proxyFilter = new RateLimitingFilter(
                ipRegistry,
                userRegistry,
                proxyAwareResolver,
                objectMapper,
                5, // login limit = 5
                5, 5, 20, 60, 20, 60, 60
        );

        String ipClientA = "203.0.113.10";
        String ipClientB = "198.51.100.20";

        // Exhaust limit for Client A (5 requests on /api/auth/login)
        for (int i = 1; i <= 5; i++) {
            MockHttpServletRequest reqA = new MockHttpServletRequest("POST", "/api/auth/login");
            reqA.setRemoteAddr("10.0.0.1"); // Render internal proxy IP
            reqA.setAttribute(com.supportai.security.ProxyAuthenticationFilter.PROXY_AUTHENTICATED_ATTR, Boolean.TRUE);
            reqA.addHeader("X-Real-Client-IP", ipClientA);
            MockHttpServletResponse resA = new MockHttpServletResponse();

            proxyFilter.doFilter(reqA, resA, filterChain);
            assertEquals(HttpStatus.OK.value(), resA.getStatus(), "Client A request " + i + " must succeed");
        }

        // 6th request from Client A must be blocked with 429
        MockHttpServletRequest reqA6 = new MockHttpServletRequest("POST", "/api/auth/login");
        reqA6.setRemoteAddr("10.0.0.1");
        reqA6.setAttribute(com.supportai.security.ProxyAuthenticationFilter.PROXY_AUTHENTICATED_ATTR, Boolean.TRUE);
        reqA6.addHeader("X-Real-Client-IP", ipClientA);
        MockHttpServletResponse resA6 = new MockHttpServletResponse();

        proxyFilter.doFilter(reqA6, resA6, filterChain);
        assertEquals(HttpStatus.TOO_MANY_REQUESTS.value(), resA6.getStatus(), "Client A 6th request must be rate limited");

        // Request from Client B (different real IP, same remoteAddr) must succeed
        MockHttpServletRequest reqB = new MockHttpServletRequest("POST", "/api/auth/login");
        reqB.setRemoteAddr("10.0.0.1");
        reqB.setAttribute(com.supportai.security.ProxyAuthenticationFilter.PROXY_AUTHENTICATED_ATTR, Boolean.TRUE);
        reqB.addHeader("X-Real-Client-IP", ipClientB);
        MockHttpServletResponse resB = new MockHttpServletResponse();

        proxyFilter.doFilter(reqB, resB, filterChain);
        assertEquals(HttpStatus.OK.value(), resB.getStatus(), "Client B request must not be affected by Client A rate limit");
    }

    private Jwt createMockJwt(String subject) {
        return new Jwt(
                "token-value",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "HS256"),
                Map.of("sub", subject, "role", "USER")
        );
    }
}
