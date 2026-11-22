package com.supportai.rate;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ClientIpResolverTest {

    @Test
    @DisplayName("Default configuration ignores X-Forwarded-For and uses direct remote address")
    void testForwardedHeadersIgnoredByDefault() {
        ClientIpResolver resolver = new ClientIpResolver("none", "");
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("192.168.1.50");
        when(request.getHeader("X-Forwarded-For")).thenReturn("203.0.113.195");

        String ip = resolver.resolveClientIp(request);
        assertEquals("192.168.1.50", ip, "X-Forwarded-For must be ignored when strategy is none");
    }

    @Test
    @DisplayName("Trusted proxy regex matches remote address and extracts client IP from X-Forwarded-For")
    void testTrustedProxyExtractsClientIp() {
        // Trusted proxy is 10.0.0.1
        ClientIpResolver resolver = new ClientIpResolver("native", "^10\\.0\\.0\\.1$");
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("10.0.0.1");
        when(request.getHeader("X-Forwarded-For")).thenReturn("203.0.113.195, 10.0.0.1");

        String ip = resolver.resolveClientIp(request);
        assertEquals("203.0.113.195", ip, "Client IP must be extracted when connecting from trusted proxy");
    }

    @Test
    @DisplayName("Untrusted remote address connecting with X-Forwarded-For is ignored")
    void testUntrustedRemoteAddressIgnoresForwardedFor() {
        ClientIpResolver resolver = new ClientIpResolver("native", "^10\\.0\\.0\\.1$");
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("192.168.1.100");
        when(request.getHeader("X-Forwarded-For")).thenReturn("203.0.113.195");

        String ip = resolver.resolveClientIp(request);
        assertEquals("192.168.1.100", ip, "X-Forwarded-For from untrusted remote address must be ignored");
    }

    @Test
    @DisplayName("Oversized IP addresses are truncated to maximum safe length")
    void testOversizedIpTruncated() {
        ClientIpResolver resolver = new ClientIpResolver("none", "");
        HttpServletRequest request = mock(HttpServletRequest.class);
        String oversizedIp = "a".repeat(100);
        when(request.getRemoteAddr()).thenReturn(oversizedIp);

        String ip = resolver.resolveClientIp(request);
        assertEquals(45, ip.length(), "Oversized IP must be bounded to maximum 45 characters");
    }

    @Test
    @DisplayName("Null or blank remote address safely returns 0.0.0.0")
    void testNullRemoteAddress() {
        ClientIpResolver resolver = new ClientIpResolver("none", "");
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn(null);

        String ip = resolver.resolveClientIp(request);
        assertEquals("0.0.0.0", ip);
    }

    @Test
    @DisplayName("IPv4 address with port has port stripped")
    void testIpv4WithPortStripped() {
        ClientIpResolver resolver = new ClientIpResolver("none", "");
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("192.168.1.1:8080");

        String ip = resolver.resolveClientIp(request);
        assertEquals("192.168.1.1", ip, "Port must be stripped from IPv4 address");
    }

    @Test
    @DisplayName("Bracketed IPv6 address with port has brackets and port stripped")
    void testBracketedIpv6WithPortStripped() {
        ClientIpResolver resolver = new ClientIpResolver("none", "");
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("[::1]:8080");

        String ip = resolver.resolveClientIp(request);
        assertEquals("::1", ip, "Brackets and port must be stripped from bracketed IPv6 address");
    }

    @Test
    @DisplayName("Ordinary IPv6 address without port preserves full address")
    void testOrdinaryIpv6WithoutPortPreserved() {
        ClientIpResolver resolver = new ClientIpResolver("none", "");
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("2001:db8::1");

        String ip = resolver.resolveClientIp(request);
        assertEquals("2001:db8::1", ip, "Ordinary IPv6 address must be preserved without alteration");
    }
}
