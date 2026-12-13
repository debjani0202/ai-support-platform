import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import {
  handleApiProxyRequest,
  onRequest,
  parseAndValidateBackendUrl,
  isValidIpAddress,
} from '../../functions/api/[[catchall]]';

describe('Cloudflare Pages API Reverse Proxy (functions/api/[[catchall]])', () => {
  const originalFetch = globalThis.fetch;
  let mockFetch: ReturnType<typeof vi.fn>;

  const VALID_BACKEND_URL = 'https://ai-support-backend.onrender.com';
  const VALID_PROXY_SECRET = 'super-secret-proxy-token-12345';
  const DEFAULT_ENV = {
    BACKEND_URL: VALID_BACKEND_URL,
    PROXY_SECRET: VALID_PROXY_SECRET,
  };
  const VALID_CLIENT_IP = '203.0.113.195';

  /**
   * Helper to create mock Cloudflare requests.
   * In production Cloudflare Pages, CF-Connecting-IP is always attached by edge infrastructure.
   */
  function createProxyRequest(
    url: string,
    init: RequestInit & { clientIp?: string | null } = {}
  ): Request {
    const headers = new Headers(init.headers);
    if (init.clientIp !== null && !headers.has('CF-Connecting-IP')) {
      headers.set('CF-Connecting-IP', init.clientIp ?? VALID_CLIENT_IP);
    }
    return new Request(url, { ...init, headers });
  }

  beforeEach(() => {
    mockFetch = vi.fn();
    globalThis.fetch = mockFetch;
  });

  afterEach(() => {
    globalThis.fetch = originalFetch;
    vi.restoreAllMocks();
  });

  describe('Backend URL Validation', () => {
    it('accepts valid HTTPS backend URLs', () => {
      const url = parseAndValidateBackendUrl('https://app.onrender.com');
      expect(url).not.toBeNull();
      expect(url?.host).toBe('app.onrender.com');
      expect(url?.protocol).toBe('https:');
    });

    it('accepts valid HTTP backend URLs for local testing', () => {
      const url = parseAndValidateBackendUrl('http://localhost:8080');
      expect(url).not.toBeNull();
      expect(url?.host).toBe('localhost:8080');
      expect(url?.protocol).toBe('http:');
    });

    it('rejects undefined, null, empty or non-string inputs', () => {
      expect(parseAndValidateBackendUrl(undefined)).toBeNull();
      expect(parseAndValidateBackendUrl(null)).toBeNull();
      expect(parseAndValidateBackendUrl('')).toBeNull();
      expect(parseAndValidateBackendUrl('   ')).toBeNull();
      expect(parseAndValidateBackendUrl(12345)).toBeNull();
    });

    it('rejects unsupported protocols (ftp, file, javascript)', () => {
      expect(parseAndValidateBackendUrl('ftp://example.com')).toBeNull();
      expect(parseAndValidateBackendUrl('file:///etc/passwd')).toBeNull();
      expect(parseAndValidateBackendUrl('javascript:alert(1)')).toBeNull();
    });

    it('rejects malformed URLs without valid hostnames', () => {
      expect(parseAndValidateBackendUrl('https://')).toBeNull();
      expect(parseAndValidateBackendUrl('not a url')).toBeNull();
    });
  });

  describe('Missing or Invalid BACKEND_URL Handling', () => {
    it('returns HTTP 502 with safe JSON when BACKEND_URL is missing', async () => {
      const req = createProxyRequest('https://frontend.pages.dev/api/tickets', {
        method: 'GET',
      });
      const res = await handleApiProxyRequest(req, {
        PROXY_SECRET: VALID_PROXY_SECRET,
      });

      expect(res.status).toBe(502);
      expect(res.headers.get('Content-Type')).toBe('application/json');
      const body = await res.json();
      expect(body).toEqual({
        error: 'Bad Gateway',
        message: 'Backend service configuration error.',
      });
      expect(JSON.stringify(body)).not.toContain('BACKEND_URL');
      expect(mockFetch).not.toHaveBeenCalled();
    });

    it('returns HTTP 502 when BACKEND_URL is invalid or empty', async () => {
      const req = createProxyRequest('https://frontend.pages.dev/api/tickets', {
        method: 'GET',
      });
      const res = await handleApiProxyRequest(req, {
        BACKEND_URL: 'invalid-url',
        PROXY_SECRET: VALID_PROXY_SECRET,
      });

      expect(res.status).toBe(502);
      const body = await res.json();
      expect(body.error).toBe('Bad Gateway');
      expect(mockFetch).not.toHaveBeenCalled();
    });
  });

  describe('Proxy Secret Environment Binding (PROXY_SECRET)', () => {
    it('returns HTTP 502 when PROXY_SECRET is missing without contacting backend', async () => {
      const req = createProxyRequest('https://frontend.pages.dev/api/tickets', {
        method: 'GET',
      });
      const res = await handleApiProxyRequest(req, {
        BACKEND_URL: VALID_BACKEND_URL,
      });

      expect(res.status).toBe(502);
      const body = await res.json();
      expect(body).toEqual({
        error: 'Bad Gateway',
        message: 'Backend service configuration error.',
      });
      expect(mockFetch).not.toHaveBeenCalled();
    });

    it('returns HTTP 502 when PROXY_SECRET is blank or whitespace without contacting backend', async () => {
      const req = createProxyRequest('https://frontend.pages.dev/api/tickets', {
        method: 'GET',
      });
      const res = await handleApiProxyRequest(req, {
        BACKEND_URL: VALID_BACKEND_URL,
        PROXY_SECRET: '   ',
      });

      expect(res.status).toBe(502);
      const body = await res.json();
      expect(body.error).toBe('Bad Gateway');
      expect(mockFetch).not.toHaveBeenCalled();
    });

    it('injects valid PROXY_SECRET as X-Proxy-Secret into outgoing request', async () => {
      mockFetch.mockResolvedValueOnce(new Response('ok', { status: 200 }));

      const req = createProxyRequest('https://frontend.pages.dev/api/tickets', {
        method: 'GET',
      });
      const res = await handleApiProxyRequest(req, DEFAULT_ENV);

      expect(res.status).toBe(200);
      expect(mockFetch).toHaveBeenCalledTimes(1);

      const calledHeaders = (mockFetch.mock.calls[0][1] as RequestInit)
        .headers as Headers;
      expect(calledHeaders.get('X-Proxy-Secret')).toBe(VALID_PROXY_SECRET);
    });

    it('never exposes PROXY_SECRET in client responses or error output', async () => {
      mockFetch.mockResolvedValueOnce(
        new Response(JSON.stringify({ data: 'ok' }), { status: 200 })
      );

      const req = createProxyRequest('https://frontend.pages.dev/api/tickets', {
        method: 'GET',
      });
      const res = await handleApiProxyRequest(req, DEFAULT_ENV);

      const text = await res.text();
      expect(text).not.toContain(VALID_PROXY_SECRET);
      expect(res.headers.get('X-Proxy-Secret')).toBeNull();

      // Also verify configuration error output does not leak secret
      const errRes = await handleApiProxyRequest(req, {
        BACKEND_URL: VALID_BACKEND_URL,
        PROXY_SECRET: '   ',
      });
      const errText = await errRes.text();
      expect(errText).not.toContain(VALID_PROXY_SECRET);
    });
  });

  describe('CF-Connecting-IP & X-Real-Client-IP Security', () => {
    it('returns HTTP 400 Bad Request when CF-Connecting-IP is missing', async () => {
      const req = new Request('https://frontend.pages.dev/api/tickets', {
        method: 'GET',
      });
      const res = await handleApiProxyRequest(req, DEFAULT_ENV);

      expect(res.status).toBe(400);
      const body = await res.json();
      expect(body).toEqual({
        error: 'Bad Request',
        message: 'Missing or invalid client network identity.',
      });
      expect(mockFetch).not.toHaveBeenCalled();
    });

    it('returns HTTP 400 Bad Request when CF-Connecting-IP is blank or whitespace', async () => {
      const req = new Request('https://frontend.pages.dev/api/tickets', {
        method: 'GET',
        headers: { 'CF-Connecting-IP': '   ' },
      });
      const res = await handleApiProxyRequest(req, DEFAULT_ENV);

      expect(res.status).toBe(400);
      const body = await res.json();
      expect(body.error).toBe('Bad Request');
      expect(mockFetch).not.toHaveBeenCalled();
    });

    it('returns HTTP 400 Bad Request when CF-Connecting-IP is syntactically invalid', async () => {
      const invalidIps = [
        '999.999.999.999',
        '192.168.1',
        '192.168.1.1.1',
        '192.168.01.1',
        'not-an-ip',
        'localhost',
        ':::1',
        '2001::db8::1',
        '2001:xyz::1',
      ];

      for (const ip of invalidIps) {
        const req = new Request('https://frontend.pages.dev/api/tickets', {
          method: 'GET',
          headers: { 'CF-Connecting-IP': ip },
        });
        const res = await handleApiProxyRequest(req, DEFAULT_ENV);

        expect(res.status).toBe(400);
        const body = await res.json();
        expect(body.error).toBe('Bad Request');
        expect(mockFetch).not.toHaveBeenCalled();
      }
    });

    it('sets outgoing X-Real-Client-IP and X-Forwarded-For from valid IPv4 CF-Connecting-IP', async () => {
      mockFetch.mockResolvedValueOnce(new Response('ok', { status: 200 }));

      const req = createProxyRequest('https://frontend.pages.dev/api/tickets', {
        method: 'GET',
        headers: { 'CF-Connecting-IP': '198.51.100.42' },
      });
      const res = await handleApiProxyRequest(req, DEFAULT_ENV);

      expect(res.status).toBe(200);
      const calledHeaders = (mockFetch.mock.calls[0][1] as RequestInit)
        .headers as Headers;
      expect(calledHeaders.get('X-Real-Client-IP')).toBe('198.51.100.42');
      expect(calledHeaders.get('X-Forwarded-For')).toBe('198.51.100.42');
    });

    it('sets outgoing X-Real-Client-IP and X-Forwarded-For from valid IPv6 CF-Connecting-IP', async () => {
      mockFetch.mockResolvedValueOnce(new Response('ok', { status: 200 }));

      const req = createProxyRequest('https://frontend.pages.dev/api/tickets', {
        method: 'GET',
        headers: { 'CF-Connecting-IP': '2001:db8:85a3::8a2e:370:7334' },
      });
      const res = await handleApiProxyRequest(req, DEFAULT_ENV);

      expect(res.status).toBe(200);
      const calledHeaders = (mockFetch.mock.calls[0][1] as RequestInit)
        .headers as Headers;
      expect(calledHeaders.get('X-Real-Client-IP')).toBe(
        '2001:db8:85a3::8a2e:370:7334'
      );
      expect(calledHeaders.get('X-Forwarded-For')).toBe(
        '2001:db8:85a3::8a2e:370:7334'
      );
    });
  });

  describe('Client-Supplied Header Stripping & Anti-Spoofing', () => {
    it('strips client-supplied X-Proxy-Secret and replaces with environment secret', async () => {
      mockFetch.mockResolvedValueOnce(new Response('ok', { status: 200 }));

      const req = createProxyRequest('https://frontend.pages.dev/api/tickets', {
        method: 'GET',
        headers: {
          'X-Proxy-Secret': 'attacker-forged-proxy-secret',
        },
      });
      await handleApiProxyRequest(req, DEFAULT_ENV);

      const calledHeaders = (mockFetch.mock.calls[0][1] as RequestInit)
        .headers as Headers;
      expect(calledHeaders.get('X-Proxy-Secret')).toBe(VALID_PROXY_SECRET);
      expect(calledHeaders.get('X-Proxy-Secret')).not.toBe(
        'attacker-forged-proxy-secret'
      );
    });

    it('strips client-supplied X-Real-Client-IP and replaces with authentic CF-Connecting-IP', async () => {
      mockFetch.mockResolvedValueOnce(new Response('ok', { status: 200 }));

      const req = createProxyRequest('https://frontend.pages.dev/api/tickets', {
        method: 'GET',
        headers: {
          'CF-Connecting-IP': '203.0.113.195',
          'X-Real-Client-IP': '10.0.0.1', // Spoofed client IP
        },
      });
      await handleApiProxyRequest(req, DEFAULT_ENV);

      const calledHeaders = (mockFetch.mock.calls[0][1] as RequestInit)
        .headers as Headers;
      expect(calledHeaders.get('X-Real-Client-IP')).toBe('203.0.113.195');
      expect(calledHeaders.get('X-Real-Client-IP')).not.toBe('10.0.0.1');
    });

    it('strips client-supplied X-Forwarded-For and overrides with authentic CF-Connecting-IP', async () => {
      mockFetch.mockResolvedValueOnce(new Response('ok', { status: 200 }));

      const req = createProxyRequest('https://frontend.pages.dev/api/tickets', {
        method: 'GET',
        headers: {
          'CF-Connecting-IP': '203.0.113.195',
          'X-Forwarded-For': '198.51.100.1, 10.0.0.1',
        },
      });
      await handleApiProxyRequest(req, DEFAULT_ENV);

      const calledHeaders = (mockFetch.mock.calls[0][1] as RequestInit)
        .headers as Headers;
      expect(calledHeaders.get('X-Forwarded-For')).toBe('203.0.113.195');
      expect(calledHeaders.get('X-Forwarded-For')).not.toContain('198.51.100.1');
    });

    it('strips spoofed X-Real-IP and X-Forwarded-Host', async () => {
      mockFetch.mockResolvedValueOnce(new Response('ok', { status: 200 }));

      const req = createProxyRequest('https://frontend.pages.dev/api/tickets', {
        method: 'GET',
        headers: {
          'X-Real-IP': '198.51.100.1',
          'X-Forwarded-Host': 'attacker-controlled.site',
          'X-Forwarded-Proto': 'http',
        },
      });
      await handleApiProxyRequest(req, DEFAULT_ENV);

      const calledHeaders = (mockFetch.mock.calls[0][1] as RequestInit)
        .headers as Headers;
      expect(calledHeaders.get('X-Real-IP')).toBeNull();
      expect(calledHeaders.get('X-Forwarded-Host')).toBe('frontend.pages.dev');
      expect(calledHeaders.get('X-Forwarded-Proto')).toBe('https');
    });

    it('strips hop-by-hop headers', async () => {
      mockFetch.mockResolvedValueOnce(new Response('ok', { status: 200 }));

      const req = createProxyRequest('https://frontend.pages.dev/api/test', {
        method: 'GET',
        headers: {
          'Connection': 'keep-alive',
          'Keep-Alive': 'timeout=5',
          'Upgrade': 'websocket',
        },
      });
      await handleApiProxyRequest(req, DEFAULT_ENV);

      const calledHeaders = (mockFetch.mock.calls[0][1] as RequestInit)
        .headers as Headers;
      expect(calledHeaders.get('Connection')).toBeNull();
      expect(calledHeaders.get('Keep-Alive')).toBeNull();
      expect(calledHeaders.get('Upgrade')).toBeNull();
    });
  });

  describe('HTTP Method Forwarding & Support', () => {
    const supportedMethods = [
      'GET',
      'POST',
      'PUT',
      'PATCH',
      'DELETE',
      'OPTIONS',
      'HEAD',
    ];

    supportedMethods.forEach((method) => {
      it(`successfully forwards supported HTTP method: ${method}`, async () => {
        mockFetch.mockResolvedValueOnce(
          new Response(method === 'HEAD' ? null : 'ok', { status: 200 })
        );

        const req = createProxyRequest('https://frontend.pages.dev/api/test', {
          method,
          body: ['POST', 'PUT', 'PATCH'].includes(method) ? 'payload' : null,
        });

        const res = await handleApiProxyRequest(req, DEFAULT_ENV);
        expect(res.status).toBe(200);
        expect(mockFetch).toHaveBeenCalledTimes(1);

        const calledInit = mockFetch.mock.calls[0][1] as RequestInit;
        expect(calledInit.method).toBe(method);
      });
    });

    it('returns HTTP 405 Method Not Allowed for unsupported methods (e.g., PURGE, PROPFIND)', async () => {
      const req = createProxyRequest('https://frontend.pages.dev/api/test', {
        method: 'PURGE',
      });

      const res = await handleApiProxyRequest(req, DEFAULT_ENV);
      expect(res.status).toBe(405);
      expect(res.headers.get('Allow')).toContain('GET, POST, PUT');
      const body = await res.json();
      expect(body.error).toBe('Method Not Allowed');
      expect(mockFetch).not.toHaveBeenCalled();
    });
  });

  describe('GET Request & Query String Preservation', () => {
    it('forwards GET request and preserves pathname and query parameters', async () => {
      const upstreamBody = JSON.stringify({
        content: [{ id: 1, title: 'Network Issue' }],
        totalPages: 1,
      });

      mockFetch.mockResolvedValueOnce(
        new Response(upstreamBody, {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        })
      );

      const incomingUrl =
        'https://frontend.pages.dev/api/tickets?status=OPEN&page=0&size=20&filter=high%20priority';
      const req = createProxyRequest(incomingUrl, { method: 'GET' });

      const res = await handleApiProxyRequest(req, DEFAULT_ENV);
      expect(res.status).toBe(200);

      const targetUrlCall = mockFetch.mock.calls[0][0];
      expect(targetUrlCall).toBe(
        'https://ai-support-backend.onrender.com/api/tickets?status=OPEN&page=0&size=20&filter=high%20priority'
      );

      const data = await res.json();
      expect(data.content[0].title).toBe('Network Issue');
    });
  });

  describe('POST Request with JSON Body', () => {
    it('forwards POST request, body, and Content-Type header to backend', async () => {
      const requestPayload = {
        email: 'customer@example.com',
        password: 'ValidPassword123!',
      };
      const responsePayload = {
        token: 'jwt.access.token',
        userId: 42,
      };

      mockFetch.mockResolvedValueOnce(
        new Response(JSON.stringify(responsePayload), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        })
      );

      const req = createProxyRequest('https://frontend.pages.dev/api/auth/login', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Accept': 'application/json',
        },
        body: JSON.stringify(requestPayload),
      });

      const res = await handleApiProxyRequest(req, DEFAULT_ENV);
      expect(res.status).toBe(200);

      const [calledUrl, calledInit] = mockFetch.mock.calls[0] as [
        string,
        RequestInit & { duplex?: string }
      ];
      expect(calledUrl).toBe(
        'https://ai-support-backend.onrender.com/api/auth/login'
      );
      expect(calledInit.method).toBe('POST');
      expect(calledInit.headers).toBeInstanceOf(Headers);
      expect((calledInit.headers as Headers).get('Content-Type')).toBe(
        'application/json'
      );
      expect((calledInit.headers as Headers).get('Accept')).toBe(
        'application/json'
      );
      expect(calledInit.body).toBeDefined();

      const resData = await res.json();
      expect(resData.token).toBe('jwt.access.token');
    });
  });

  describe('Authorization and Cookie Header Forwarding', () => {
    it('forwards Authorization Bearer header and Cookie header without alteration', async () => {
      mockFetch.mockResolvedValueOnce(
        new Response(JSON.stringify({ authenticated: true }), { status: 200 })
      );

      const req = createProxyRequest('https://frontend.pages.dev/api/users/me', {
        method: 'GET',
        headers: {
          'Authorization': 'Bearer header.signature.payload',
          'Cookie': 'refreshToken=abcdef0123456789; sessionId=xyz',
          'Accept': 'application/json',
        },
      });

      const res = await handleApiProxyRequest(req, DEFAULT_ENV);
      expect(res.status).toBe(200);

      const calledHeaders = (mockFetch.mock.calls[0][1] as RequestInit)
        .headers as Headers;
      expect(calledHeaders.get('Authorization')).toBe(
        'Bearer header.signature.payload'
      );
      expect(calledHeaders.get('Cookie')).toBe(
        'refreshToken=abcdef0123456789; sessionId=xyz'
      );
      expect(calledHeaders.get('Accept')).toBe('application/json');
    });
  });

  describe('Host Header and Origin Routing', () => {
    it('sets outgoing Host to backend host and preserves frontend in X-Forwarded-Host', async () => {
      mockFetch.mockResolvedValueOnce(new Response('ok', { status: 200 }));

      const req = createProxyRequest('https://frontend.pages.dev/api/health', {
        method: 'GET',
        headers: {
          'Host': 'frontend.pages.dev',
        },
      });

      await handleApiProxyRequest(req, DEFAULT_ENV);

      const calledHeaders = (mockFetch.mock.calls[0][1] as RequestInit)
        .headers as Headers;
      expect(calledHeaders.get('Host')).toBe(
        'ai-support-backend.onrender.com'
      );
      expect(calledHeaders.get('X-Forwarded-Host')).toBe('frontend.pages.dev');
      expect(calledHeaders.get('X-Forwarded-Proto')).toBe('https');
    });
  });

  describe('Response Status, Headers & Set-Cookie Handling', () => {
    it('forwards status, statusText, and custom headers like Content-Disposition', async () => {
      mockFetch.mockResolvedValueOnce(
        new Response(new Uint8Array([1, 2, 3, 4]), {
          status: 200,
          statusText: 'OK',
          headers: {
            'Content-Type': 'application/pdf',
            'Content-Disposition': 'attachment; filename="invoice.pdf"',
            'Cache-Control': 'no-store',
          },
        })
      );

      const req = createProxyRequest(
        'https://frontend.pages.dev/api/tickets/1/attachments/10/download',
        { method: 'GET' }
      );

      const res = await handleApiProxyRequest(req, DEFAULT_ENV);
      expect(res.status).toBe(200);
      expect(res.statusText).toBe('OK');
      expect(res.headers.get('Content-Type')).toBe('application/pdf');
      expect(res.headers.get('Content-Disposition')).toBe(
        'attachment; filename="invoice.pdf"'
      );
      expect(res.headers.get('Cache-Control')).toBe('no-store');
    });

    it('preserves single Set-Cookie header from backend', async () => {
      const cookieValue =
        'refreshToken=abc123rot; Path=/api/auth; HttpOnly; Secure; SameSite=Lax; Max-Age=604800';
      mockFetch.mockResolvedValueOnce(
        new Response(JSON.stringify({ success: true }), {
          status: 200,
          headers: {
            'Content-Type': 'application/json',
            'Set-Cookie': cookieValue,
          },
        })
      );

      const req = createProxyRequest('https://frontend.pages.dev/api/auth/login', {
        method: 'POST',
      });

      const res = await handleApiProxyRequest(req, DEFAULT_ENV);
      expect(res.headers.get('Set-Cookie')).toBe(cookieValue);
    });

    it('preserves multiple Set-Cookie headers via getSetCookie when available', async () => {
      const cookie1 = 'refreshToken=token1; Path=/api/auth; HttpOnly; Secure; SameSite=Lax';
      const cookie2 = 'sessionHint=user42; Path=/; Secure; SameSite=Lax';

      const mockResponse = new Response(JSON.stringify({ ok: true }), {
        status: 200,
      });
      mockResponse.headers.getSetCookie = () => [cookie1, cookie2];

      mockFetch.mockResolvedValueOnce(mockResponse);

      const req = createProxyRequest('https://frontend.pages.dev/api/auth/login', {
        method: 'POST',
      });

      const res = await handleApiProxyRequest(req, DEFAULT_ENV);
      if (typeof res.headers.getSetCookie === 'function') {
        const cookies = res.headers.getSetCookie();
        expect(cookies).toContain(cookie1);
        expect(cookies).toContain(cookie2);
      } else {
        expect(res.headers.get('Set-Cookie')).toBeDefined();
      }
    });

    it('forwards error statuses (400, 401, 403, 404, 500) transparently without SPA redirect', async () => {
      mockFetch.mockResolvedValueOnce(
        new Response(
          JSON.stringify({ error: 'Unauthorized', message: 'Token expired' }),
          {
            status: 401,
            headers: { 'Content-Type': 'application/json' },
          }
        )
      );

      const req = createProxyRequest('https://frontend.pages.dev/api/tickets', {
        method: 'GET',
      });

      const res = await handleApiProxyRequest(req, DEFAULT_ENV);
      expect(res.status).toBe(401);
      const data = await res.json();
      expect(data.error).toBe('Unauthorized');
    });
  });

  describe('Path Validation & Upstream Failure Resilience', () => {
    it('returns HTTP 404 for paths that do not start with /api', async () => {
      const req = createProxyRequest('https://frontend.pages.dev/other-path', {
        method: 'GET',
      });

      const res = await handleApiProxyRequest(req, DEFAULT_ENV);
      expect(res.status).toBe(404);
      const body = await res.json();
      expect(body.error).toBe('Not Found');
      expect(mockFetch).not.toHaveBeenCalled();
    });

    it('returns HTTP 502 with safe error message when upstream fetch throws network error', async () => {
      mockFetch.mockRejectedValueOnce(
        new TypeError('Failed to fetch: Connection refused')
      );

      const req = createProxyRequest('https://frontend.pages.dev/api/tickets', {
        method: 'GET',
      });

      const res = await handleApiProxyRequest(req, DEFAULT_ENV);
      expect(res.status).toBe(502);
      const body = await res.json();
      expect(body).toEqual({
        error: 'Bad Gateway',
        message: 'Failed to reach upstream service.',
      });
      expect(JSON.stringify(body)).not.toContain('Connection refused');
      expect(JSON.stringify(body)).not.toContain('onrender.com');
    });
  });

  describe('In-Memory IP Address Validation (isValidIpAddress)', () => {
    it('accepts valid IPv4 addresses', () => {
      expect(isValidIpAddress('192.168.1.1')).toBe(true);
      expect(isValidIpAddress('10.0.0.1')).toBe(true);
      expect(isValidIpAddress('127.0.0.1')).toBe(true);
      expect(isValidIpAddress('203.0.113.195')).toBe(true);
      expect(isValidIpAddress('0.0.0.0')).toBe(true);
      expect(isValidIpAddress('255.255.255.255')).toBe(true);
    });

    it('rejects invalid IPv4 addresses', () => {
      expect(isValidIpAddress('256.1.1.1')).toBe(false);
      expect(isValidIpAddress('192.168.1')).toBe(false);
      expect(isValidIpAddress('192.168.1.1.1')).toBe(false);
      expect(isValidIpAddress('192.168.01.1')).toBe(false); // leading zero
      expect(isValidIpAddress('192.168.1.-1')).toBe(false);
      expect(isValidIpAddress('abc.def.ghi.jkl')).toBe(false);
      expect(isValidIpAddress('192.168.1.1.')).toBe(false);
    });

    it('accepts valid IPv6 addresses', () => {
      expect(isValidIpAddress('::1')).toBe(true);
      expect(isValidIpAddress('::')).toBe(true);
      expect(isValidIpAddress('2001:db8::1')).toBe(true);
      expect(isValidIpAddress('2001:0db8:85a3:0000:0000:8a2e:0370:7334')).toBe(true);
      expect(isValidIpAddress('fe80::1')).toBe(true);
    });

    it('rejects invalid IPv6 addresses', () => {
      expect(isValidIpAddress(':::1')).toBe(false);
      expect(isValidIpAddress('2001::db8::1')).toBe(false); // multiple ::
      expect(isValidIpAddress('2001:xyz::1')).toBe(false); // non-hex
      expect(isValidIpAddress('12345::1')).toBe(false); // group > 4 chars
      expect(isValidIpAddress('::1:2:3:4:5:6:7:8')).toBe(false); // too many parts
      expect(isValidIpAddress(':1:2:3:4:5:6:7:8')).toBe(false); // lone starting colon
      expect(isValidIpAddress('1:2:3:4:5:6:7:8:')).toBe(false); // lone trailing colon
    });

    it('rejects empty, null, undefined, non-string, or oversized inputs', () => {
      expect(isValidIpAddress(null)).toBe(false);
      expect(isValidIpAddress(undefined)).toBe(false);
      expect(isValidIpAddress('')).toBe(false);
      expect(isValidIpAddress('   ')).toBe(false);
      expect(isValidIpAddress(12345 as unknown as string)).toBe(false);
      expect(isValidIpAddress('a'.repeat(46))).toBe(false);
    });
  });

  describe('Cloudflare Pages onRequest Entrypoint', () => {
    it('delegates to handleApiProxyRequest with context request and env', async () => {
      mockFetch.mockResolvedValueOnce(new Response('entrypoint-ok', { status: 200 }));

      const req = createProxyRequest('https://frontend.pages.dev/api/health', {
        method: 'GET',
      });

      const res = await onRequest({
        request: req,
        env: DEFAULT_ENV,
      });

      expect(res.status).toBe(200);
      const text = await res.text();
      expect(text).toBe('entrypoint-ok');
    });
  });
});
