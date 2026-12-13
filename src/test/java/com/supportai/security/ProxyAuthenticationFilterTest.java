package com.supportai.security;

import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class ProxyAuthenticationFilterTest {

    private static final String TEST_SECRET = "super-secure-production-proxy-secret-256";

    private ProxyAuthenticationFilter filter;
    private HttpServletRequest request;
    private HttpServletResponse response;
    private FilterChain filterChain;
    private StringWriter responseWriter;

    @BeforeEach
    void setUp() throws IOException {
        filter = new ProxyAuthenticationFilter(TEST_SECRET, new ObjectMapper());
        request = mock(HttpServletRequest.class);
        response = mock(HttpServletResponse.class);
        filterChain = mock(FilterChain.class);
        responseWriter = new StringWriter();
        when(response.getWriter()).thenReturn(new PrintWriter(responseWriter));
    }

    @Test
    @DisplayName("Disabled proxy authentication passes all requests without secret check")
    void disabledProxyAuth_passesAllRequests() throws ServletException, IOException {
        ProxyAuthenticationFilter disabledFilter = new ProxyAuthenticationFilter("", new ObjectMapper());
        when(request.getRequestURI()).thenReturn("/api/tickets");
        when(request.getMethod()).thenReturn("GET");

        disabledFilter.doFilter(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verify(request, never()).setAttribute(eq(ProxyAuthenticationFilter.PROXY_AUTHENTICATED_ATTR), any());
        verify(response, never()).setStatus(anyInt());
    }

    @Test
    @DisplayName("Valid proxy secret sets authenticated attribute and continues filter chain")
    void validSecret_authenticatesAndContinues() throws ServletException, IOException {
        when(request.getRequestURI()).thenReturn("/api/auth/login");
        when(request.getMethod()).thenReturn("POST");
        when(request.getHeader(ProxyAuthenticationFilter.PROXY_SECRET_HEADER)).thenReturn(TEST_SECRET);

        filter.doFilter(request, response, filterChain);

        verify(request).setAttribute(ProxyAuthenticationFilter.PROXY_AUTHENTICATED_ATTR, Boolean.TRUE);
        verify(filterChain).doFilter(request, response);
        verify(response, never()).setStatus(anyInt());
    }

    @Test
    @DisplayName("Missing proxy secret returns HTTP 403 Forbidden with generic message")
    void missingSecret_returnsForbidden() throws ServletException, IOException {
        when(request.getRequestURI()).thenReturn("/api/auth/login");
        when(request.getMethod()).thenReturn("POST");
        when(request.getHeader(ProxyAuthenticationFilter.PROXY_SECRET_HEADER)).thenReturn(null);

        filter.doFilter(request, response, filterChain);

        verify(response).setStatus(HttpServletResponse.SC_FORBIDDEN);
        verify(filterChain, never()).doFilter(request, response);
        verify(request, never()).setAttribute(eq(ProxyAuthenticationFilter.PROXY_AUTHENTICATED_ATTR), any());

        String json = responseWriter.toString();
        assertThat(json).contains("\"status\":403");
        assertThat(json).contains("\"error\":\"Forbidden\"");
        assertThat(json).contains("\"message\":\"Access denied\"");
        assertThat(json).doesNotContain(TEST_SECRET);
    }

    @Test
    @DisplayName("Invalid proxy secret returns HTTP 403 Forbidden")
    void invalidSecret_returnsForbidden() throws ServletException, IOException {
        when(request.getRequestURI()).thenReturn("/api/tickets");
        when(request.getMethod()).thenReturn("GET");
        when(request.getHeader(ProxyAuthenticationFilter.PROXY_SECRET_HEADER)).thenReturn("wrong-secret-token");

        filter.doFilter(request, response, filterChain);

        verify(response).setStatus(HttpServletResponse.SC_FORBIDDEN);
        verify(filterChain, never()).doFilter(request, response);
        verify(request, never()).setAttribute(eq(ProxyAuthenticationFilter.PROXY_AUTHENTICATED_ATTR), any());
    }

    @Test
    @DisplayName("CORS preflight OPTIONS request is exempt from proxy secret requirement")
    void corsPreflight_isExemptFromSecret() throws ServletException, IOException {
        when(request.getRequestURI()).thenReturn("/api/tickets");
        when(request.getMethod()).thenReturn("OPTIONS");

        filter.doFilter(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verify(response, never()).setStatus(HttpServletResponse.SC_FORBIDDEN);
        verify(request, never()).setAttribute(eq(ProxyAuthenticationFilter.PROXY_AUTHENTICATED_ATTR), any());
    }

    @Test
    @DisplayName("Health check endpoint /api/health is exempt from proxy secret requirement")
    void apiHealth_isExemptFromSecret() throws ServletException, IOException {
        when(request.getRequestURI()).thenReturn("/api/health");
        when(request.getMethod()).thenReturn("GET");

        filter.doFilter(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verify(response, never()).setStatus(HttpServletResponse.SC_FORBIDDEN);
        verify(request, never()).setAttribute(eq(ProxyAuthenticationFilter.PROXY_AUTHENTICATED_ATTR), any());
    }

    @Test
    @DisplayName("Health check endpoint /actuator/health is exempt from proxy secret requirement")
    void actuatorHealth_isExemptFromSecret() throws ServletException, IOException {
        when(request.getRequestURI()).thenReturn("/actuator/health");
        when(request.getMethod()).thenReturn("GET");

        filter.doFilter(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verify(response, never()).setStatus(HttpServletResponse.SC_FORBIDDEN);
        verify(request, never()).setAttribute(eq(ProxyAuthenticationFilter.PROXY_AUTHENTICATED_ATTR), any());
    }
}
