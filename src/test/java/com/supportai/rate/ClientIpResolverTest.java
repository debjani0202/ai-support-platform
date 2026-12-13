package com.supportai.rate;

import com.supportai.security.ProxyAuthenticationFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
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

    // --- Proxy Authentication & Trusted X-Real-Client-IP Tests ---

    @Test
    @DisplayName("When proxy auth is enabled and verified, extracts client IP from X-Real-Client-IP")
    void testProxyAuthVerified_extractsRealClientIp() {
        ClientIpResolver resolver = new ClientIpResolver("none", "", "secret123");
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute(ProxyAuthenticationFilter.PROXY_AUTHENTICATED_ATTR)).thenReturn(Boolean.TRUE);
        when(request.getHeader("X-Real-Client-IP")).thenReturn("203.0.113.195");
        when(request.getRemoteAddr()).thenReturn("10.0.0.1");

        String ip = resolver.resolveClientIp(request);
        assertEquals("203.0.113.195", ip, "Must extract validated client IP when proxy auth succeeded");
    }

    @Test
    @DisplayName("When proxy auth is enabled and verified, extracts valid IPv6 from X-Real-Client-IP")
    void testProxyAuthVerified_extractsValidIpv6() {
        ClientIpResolver resolver = new ClientIpResolver("none", "", "secret123");
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute(ProxyAuthenticationFilter.PROXY_AUTHENTICATED_ATTR)).thenReturn(Boolean.TRUE);
        when(request.getHeader("X-Real-Client-IP")).thenReturn("2001:db8:85a3::8a2e:370:7334");
        when(request.getRemoteAddr()).thenReturn("10.0.0.1");

        String ip = resolver.resolveClientIp(request);
        assertEquals("2001:db8:85a3::8a2e:370:7334", ip);
    }

    @Test
    @DisplayName("When proxy auth is enabled but request was NOT verified, ignores X-Real-Client-IP and uses remoteAddr")
    void testProxyAuthUnverified_ignoresRealClientIp() {
        ClientIpResolver resolver = new ClientIpResolver("none", "", "secret123");
        HttpServletRequest request = mock(HttpServletRequest.class);
        // Attribute not set or false (direct request to Render without proxy secret)
        when(request.getAttribute(ProxyAuthenticationFilter.PROXY_AUTHENTICATED_ATTR)).thenReturn(null);
        when(request.getHeader("X-Real-Client-IP")).thenReturn("198.51.100.99");
        when(request.getRemoteAddr()).thenReturn("10.0.0.1");

        String ip = resolver.resolveClientIp(request);
        assertEquals("10.0.0.1", ip, "Must ignore X-Real-Client-IP when proxy authentication did not succeed");
    }

    @Test
    @DisplayName("When proxy auth is enabled and verified, invalid IP in X-Real-Client-IP safely falls back to remoteAddr")
    void testProxyAuthVerified_invalidIpFallsBack() {
        ClientIpResolver resolver = new ClientIpResolver("none", "", "secret123");
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute(ProxyAuthenticationFilter.PROXY_AUTHENTICATED_ATTR)).thenReturn(Boolean.TRUE);
        when(request.getHeader("X-Real-Client-IP")).thenReturn("not-an-ip-address.evil.com");
        when(request.getRemoteAddr()).thenReturn("10.0.0.1");

        String ip = resolver.resolveClientIp(request);
        assertEquals("10.0.0.1", ip, "Must safely fall back to remoteAddr on invalid IP syntax");
    }

    @Test
    @DisplayName("When proxy auth is enabled and verified, missing X-Real-Client-IP safely falls back to remoteAddr")
    void testProxyAuthVerified_missingRealClientIpFallsBack() {
        ClientIpResolver resolver = new ClientIpResolver("none", "", "secret123");
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute(ProxyAuthenticationFilter.PROXY_AUTHENTICATED_ATTR)).thenReturn(Boolean.TRUE);
        when(request.getHeader("X-Real-Client-IP")).thenReturn(null);
        when(request.getRemoteAddr()).thenReturn("10.0.0.1");

        String ip = resolver.resolveClientIp(request);
        assertEquals("10.0.0.1", ip);
    }

    // --- Static IP Validation Unit Tests (No DNS lookups) ---

    @Test
    @DisplayName("isValidIpAddress correctly validates IPv4 literals")
    void testIsValidIpAddress_ipv4() {
        assertTrue(ClientIpResolver.isValidIpAddress("127.0.0.1"));
        assertTrue(ClientIpResolver.isValidIpAddress("192.168.1.1"));
        assertTrue(ClientIpResolver.isValidIpAddress("203.0.113.195"));
        assertTrue(ClientIpResolver.isValidIpAddress("255.255.255.255"));
        assertTrue(ClientIpResolver.isValidIpAddress("0.0.0.0"));

        assertFalse(ClientIpResolver.isValidIpAddress("256.1.1.1"));
        assertFalse(ClientIpResolver.isValidIpAddress("1.1.1.1.1"));
        assertFalse(ClientIpResolver.isValidIpAddress("1.1.1"));
        assertFalse(ClientIpResolver.isValidIpAddress("1.1.1.-1"));
        assertFalse(ClientIpResolver.isValidIpAddress("1.1.1.01")); // Octal-style leading zero
        assertFalse(ClientIpResolver.isValidIpAddress("192.168.1.1 "));
        assertFalse(ClientIpResolver.isValidIpAddress("abc.def.ghi.jkl"));
    }

    @Test
    @DisplayName("isValidIpAddress correctly validates IPv6 literals")
    void testIsValidIpAddress_ipv6() {
        assertTrue(ClientIpResolver.isValidIpAddress("::1"));
        assertTrue(ClientIpResolver.isValidIpAddress("2001:db8::1"));
        assertTrue(ClientIpResolver.isValidIpAddress("fe80::1"));
        assertTrue(ClientIpResolver.isValidIpAddress("2001:0db8:85a3:0000:0000:8a2e:0370:7334"));

        assertFalse(ClientIpResolver.isValidIpAddress(":::"));
        assertFalse(ClientIpResolver.isValidIpAddress("2001:db8::1::2")); // Multiple ::
        assertFalse(ClientIpResolver.isValidIpAddress("localhost"));
        assertFalse(ClientIpResolver.isValidIpAddress("google.com"));
        assertFalse(ClientIpResolver.isValidIpAddress(null));
        assertFalse(ClientIpResolver.isValidIpAddress(""));
    }
}
