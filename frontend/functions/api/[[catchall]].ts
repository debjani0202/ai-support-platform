/**
 * Cloudflare Pages Function: API Reverse Proxy
 *
 * Intercepts incoming `/api/*` requests and securely proxies them to the
 * backend service configured via the `BACKEND_URL` environment binding.
 *
 * Preserves HTTP methods, query strings, request bodies, authentication headers,
 * and cookies while preventing header spoofing and open-proxy abuse.
 */

export interface Env {
  BACKEND_URL?: string;
  PROXY_SECRET?: string;
  [key: string]: unknown;
}

export interface PagesContext {
  request: Request;
  env: Env;
  params?: Record<string, string | string[]>;
  waitUntil?: (promise: Promise<unknown>) => void;
  next?: (input?: Request | string, init?: RequestInit) => Promise<Response>;
  data?: Record<string, unknown>;
}

const SUPPORTED_METHODS = new Set([
  'GET',
  'POST',
  'PUT',
  'PATCH',
  'DELETE',
  'OPTIONS',
  'HEAD',
]);

const HOP_BY_HOP_HEADERS = new Set([
  'connection',
  'keep-alive',
  'proxy-authenticate',
  'proxy-authorization',
  'te',
  'trailer',
  'transfer-encoding',
  'upgrade',
]);

// Untrusted client-supplied headers that could spoof network identity or proxy authentication
const UNTRUSTED_CLIENT_HEADERS = new Set([
  'x-forwarded-for',
  'x-real-ip',
  'x-forwarded-proto',
  'x-forwarded-host',
  'x-forwarded-port',
  'x-forwarded-server',
  'x-proxy-secret',
  'x-real-client-ip',
]);

const MAX_IP_LENGTH = 45;

/**
 * Validates whether an IP address is syntactically valid IPv4 or IPv6.
 * Performs strictly in-memory validation with zero DNS lookups.
 */
export function isValidIpAddress(ip: string | null | undefined): boolean {
  if (!ip || typeof ip !== 'string') {
    return false;
  }
  const trimmed = ip.trim();
  if (trimmed.length === 0 || trimmed.length > MAX_IP_LENGTH) {
    return false;
  }
  return isValidIpv4(trimmed) || isValidIpv6(trimmed);
}

function isValidIpv4(ip: string): boolean {
  if (!ip.includes('.')) {
    return false;
  }
  const parts = ip.split('.');
  if (parts.length !== 4) {
    return false;
  }
  for (const part of parts) {
    if (part.length === 0 || part.length > 3) {
      return false;
    }
    for (let i = 0; i < part.length; i++) {
      const code = part.charCodeAt(i);
      if (code < 48 || code > 57) {
        return false;
      }
    }
    if (part.length > 1 && part.startsWith('0')) {
      return false;
    }
    const val = Number(part);
    if (val < 0 || val > 255) {
      return false;
    }
  }
  return true;
}

function isValidIpv6(ip: string): boolean {
  if (!ip.includes(':')) {
    return false;
  }
  if (ip.includes(':::')) {
    return false;
  }
  const doubleColonIndex = ip.indexOf('::');
  if (doubleColonIndex !== -1 && ip.indexOf('::', doubleColonIndex + 2) !== -1) {
    return false;
  }
  if (ip.startsWith(':') && !ip.startsWith('::')) {
    return false;
  }
  if (ip.endsWith(':') && !ip.endsWith('::')) {
    return false;
  }
  const parts = ip.split(':');
  if (doubleColonIndex === -1 && parts.length !== 8) {
    return false;
  }
  if (doubleColonIndex !== -1 && parts.length > 8) {
    return false;
  }
  for (const part of parts) {
    if (part.length === 0) {
      continue;
    }
    if (part.length > 4) {
      return false;
    }
    for (let i = 0; i < part.length; i++) {
      const c = part.charAt(i);
      const isHex =
        (c >= '0' && c <= '9') ||
        (c >= 'a' && c <= 'f') ||
        (c >= 'A' && c <= 'F');
      if (!isHex) {
        return false;
      }
    }
  }
  return true;
}

/**
 * Validates and normalizes the backend URL.
 * Requires http: or https: protocol and a valid hostname.
 * Returns null if the URL is missing, blank, or malformed.
 */
export function parseAndValidateBackendUrl(rawUrl: unknown): URL | null {
  if (typeof rawUrl !== 'string' || !rawUrl.trim()) {
    return null;
  }
  try {
    const parsed = new URL(rawUrl.trim());
    if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
      return null;
    }
    if (!parsed.hostname) {
      return null;
    }
    return parsed;
  } catch {
    return null;
  }
}

/**
 * Core proxy request handler.
 * Exported separately to enable comprehensive, isolated unit testing.
 */
export async function handleApiProxyRequest(
  request: Request,
  env: Env
): Promise<Response> {
  const method = request.method.toUpperCase();

  // 1. Method validation
  if (!SUPPORTED_METHODS.has(method)) {
    return new Response(
      JSON.stringify({
        error: 'Method Not Allowed',
        message: `HTTP method ${request.method} is not supported.`,
      }),
      {
        status: 405,
        headers: {
          'Content-Type': 'application/json',
          'Allow': Array.from(SUPPORTED_METHODS).join(', '),
        },
      }
    );
  }

  // 2. Validate backend URL environment binding
  const backendBaseUrl = parseAndValidateBackendUrl(env?.BACKEND_URL);
  if (!backendBaseUrl) {
    // Never expose variable names, secrets, or internal details
    return new Response(
      JSON.stringify({
        error: 'Bad Gateway',
        message: 'Backend service configuration error.',
      }),
      {
        status: 502,
        headers: { 'Content-Type': 'application/json' },
      }
    );
  }

  // 3. Validate proxy secret environment binding
  const rawProxySecret = env?.PROXY_SECRET;
  if (typeof rawProxySecret !== 'string' || !rawProxySecret.trim()) {
    // Fail closed with generic 502 without exposing secret or variable name
    return new Response(
      JSON.stringify({
        error: 'Bad Gateway',
        message: 'Backend service configuration error.',
      }),
      {
        status: 502,
        headers: { 'Content-Type': 'application/json' },
      }
    );
  }
  const proxySecret = rawProxySecret.trim();

  // 4. Validate and construct destination URL
  let incomingUrl: URL;
  try {
    incomingUrl = new URL(request.url);
  } catch {
    return new Response(
      JSON.stringify({
        error: 'Bad Request',
        message: 'Malformed request URL.',
      }),
      {
        status: 400,
        headers: { 'Content-Type': 'application/json' },
      }
    );
  }

  // Ensure path is an API path
  if (!incomingUrl.pathname.startsWith('/api/') && incomingUrl.pathname !== '/api') {
    return new Response(
      JSON.stringify({
        error: 'Not Found',
        message: 'Invalid API endpoint path.',
      }),
      {
        status: 404,
        headers: { 'Content-Type': 'application/json' },
      }
    );
  }

  // Target URL resolves relative to backend origin preserving path and search query
  const targetUrl = new URL(
    incomingUrl.pathname + incomingUrl.search,
    backendBaseUrl.origin
  );

  // Prevent SSRF or destination escaping: host and protocol must match backendBaseUrl exactly
  if (
    targetUrl.host !== backendBaseUrl.host ||
    targetUrl.protocol !== backendBaseUrl.protocol
  ) {
    return new Response(
      JSON.stringify({
        error: 'Bad Gateway',
        message: 'Invalid destination routing.',
      }),
      {
        status: 502,
        headers: { 'Content-Type': 'application/json' },
      }
    );
  }

  // 5. Validate client network identity from Cloudflare's trusted CF-Connecting-IP header
  const rawConnectingIp = request.headers.get('cf-connecting-ip');
  if (!rawConnectingIp || !isValidIpAddress(rawConnectingIp)) {
    return new Response(
      JSON.stringify({
        error: 'Bad Request',
        message: 'Missing or invalid client network identity.',
      }),
      {
        status: 400,
        headers: { 'Content-Type': 'application/json' },
      }
    );
  }
  const clientIp = rawConnectingIp.trim();

  // 6. Construct outgoing headers with anti-spoofing protection
  const outgoingHeaders = new Headers();

  for (const [key, value] of request.headers.entries()) {
    const lowerKey = key.toLowerCase();

    // Strip hop-by-hop headers
    if (HOP_BY_HOP_HEADERS.has(lowerKey)) {
      continue;
    }

    // Reject client-supplied spoofed network identity or proxy authentication headers
    if (UNTRUSTED_CLIENT_HEADERS.has(lowerKey)) {
      continue;
    }

    // Host header will be set explicitly to the backend host
    if (lowerKey === 'host') {
      continue;
    }

    outgoingHeaders.set(key, value);
  }

  // Set required proxy and trust boundary headers
  // Host must be the backend hostname for Render SNI and virtual routing
  outgoingHeaders.set('Host', backendBaseUrl.host);
  // Preserve original frontend host and scheme
  outgoingHeaders.set('X-Forwarded-Host', incomingUrl.host);
  outgoingHeaders.set(
    'X-Forwarded-Proto',
    incomingUrl.protocol.replace(':', '')
  );

  // Authenticate to backend using shared secret
  outgoingHeaders.set('X-Proxy-Secret', proxySecret);

  // Forward validated authentic edge client IP to backend
  outgoingHeaders.set('X-Real-Client-IP', clientIp);
  outgoingHeaders.set('X-Forwarded-For', clientIp);

  // 5. Prepare request payload
  const hasBody = !['GET', 'HEAD'].includes(method) && request.body !== null;
  const fetchInit: RequestInit & { duplex?: string } = {
    method,
    headers: outgoingHeaders,
    redirect: 'manual',
  };

  if (hasBody) {
    fetchInit.body = request.body;
    // duplex: 'half' is required by modern Fetch implementations when body is a stream
    fetchInit.duplex = 'half';
  }

  // 6. Forward request to upstream backend
  let upstreamResponse: Response;
  try {
    upstreamResponse = await fetch(targetUrl.toString(), fetchInit as RequestInit);
  } catch {
    // Return safe JSON error without exposing backend URL
    return new Response(
      JSON.stringify({
        error: 'Bad Gateway',
        message: 'Failed to reach upstream service.',
      }),
      {
        status: 502,
        headers: { 'Content-Type': 'application/json' },
      }
    );
  }

  // 7. Process and forward upstream response headers
  const responseHeaders = new Headers();

  for (const [key, value] of upstreamResponse.headers.entries()) {
    const lowerKey = key.toLowerCase();

    if (HOP_BY_HOP_HEADERS.has(lowerKey)) {
      continue;
    }

    // Set-Cookie is handled separately to preserve multiple cookies
    if (lowerKey === 'set-cookie') {
      continue;
    }

    responseHeaders.set(key, value);
  }

  // Preserve all Set-Cookie headers accurately
  if (typeof upstreamResponse.headers.getSetCookie === 'function') {
    const cookies = upstreamResponse.headers.getSetCookie();
    for (const cookie of cookies) {
      responseHeaders.append('Set-Cookie', cookie);
    }
  } else {
    const singleCookie = upstreamResponse.headers.get('set-cookie');
    if (singleCookie) {
      responseHeaders.set('Set-Cookie', singleCookie);
    }
  }

  // 8. Return response directly (never redirect into SPA fallback)
  return new Response(upstreamResponse.body, {
    status: upstreamResponse.status,
    statusText: upstreamResponse.statusText,
    headers: responseHeaders,
  });
}

/**
 * Cloudflare Pages Function entrypoint
 */
export const onRequest = async (context: PagesContext): Promise<Response> => {
  return handleApiProxyRequest(context.request, context.env);
};
