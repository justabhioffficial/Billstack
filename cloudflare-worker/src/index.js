/**
 * Dhanvarya API Proxy — Free Cloudflare Worker
 * Proxies API requests to the Spring Boot backend on Render with strict CORS,
 * security headers, multipart upload streaming, and graceful cold-start errors.
 */

const HOP_BY_HOP_HEADERS = new Set([
  'host',
  'connection',
  'keep-alive',
  'proxy-authenticate',
  'proxy-authorization',
  'te',
  'trailer',
  'transfer-encoding',
  'upgrade',
  'cf-connecting-ip',
  'cf-ipcountry',
  'cf-ray',
  'cf-visitor',
]);

function getAllowedOrigins(env) {
  const raw = env.ALLOWED_ORIGINS || '';
  return raw
    .split(',')
    .map((o) => o.trim())
    .filter((o) => o && o !== '*');
}

function resolveCorsHeaders(request, env) {
  const origin = request.headers.get('Origin');
  const headers = new Headers();
  headers.set('Vary', 'Origin');

  if (origin) {
    const allowed = getAllowedOrigins(env);
    if (allowed.includes(origin)) {
      headers.set('Access-Control-Allow-Origin', origin);
      headers.set('Access-Control-Allow-Credentials', 'true');
      headers.set('Access-Control-Allow-Methods', 'GET, POST, PUT, PATCH, DELETE, OPTIONS');
      headers.set(
        'Access-Control-Allow-Headers',
        'Authorization, Content-Type, Accept, Cache-Control, Pragma, Expires, X-Requested-With, X-Razorpay-Signature, X-Razorpay-Event'
      );
      headers.set('Access-Control-Expose-Headers', 'Content-Disposition');
      headers.set('Access-Control-Max-Age', '3600');
    }
  }
  return headers;
}

function addSecurityHeaders(headers) {
  headers.set('X-Content-Type-Options', 'nosniff');
  headers.set('Referrer-Policy', 'strict-origin-when-cross-origin');
}

export default {
  async fetch(request, env) {
    const corsHeaders = resolveCorsHeaders(request, env);

    // Handle CORS preflight directly at Cloudflare edge (fast, 0ms Render hit)
    if (request.method === 'OPTIONS') {
      addSecurityHeaders(corsHeaders);
      return new Response(null, { status: 204, headers: corsHeaders });
    }

    const originBase = (env.ORIGIN_URL || '').replace(/\/+$/, '');
    if (!originBase) {
      const errHeaders = new Headers(corsHeaders);
      errHeaders.set('Content-Type', 'application/json');
      addSecurityHeaders(errHeaders);
      return new Response(
        JSON.stringify({ success: false, message: 'ORIGIN_URL is not configured.', code: 'PROXY_MISCONFIGURED' }),
        { status: 500, headers: errHeaders }
      );
    }

    const incomingUrl = new URL(request.url);
    // Dedicated lightweight edge health endpoint
    if (incomingUrl.pathname === '/_proxy/health') {
      const h = new Headers(corsHeaders);
      h.set('Content-Type', 'application/json');
      addSecurityHeaders(h);
      return new Response(
        JSON.stringify({ status: 'UP', service: 'Dhanvarya API Proxy', origin: originBase }),
        { status: 200, headers: h }
      );
    }

    // Dedicated Android APK download route with proper APK MIME type & Content-Disposition
    // (Firebase Spark blocks .apk files and GitHub raw serves application/octet-stream without attachment filename)
    if (
      (request.method === 'GET' || request.method === 'HEAD') &&
      (incomingUrl.pathname === '/download/Dhanvarya.apk' || incomingUrl.pathname === '/download/dhanvarya.apk')
    ) {
      const apkUpstreamUrl =
        env.APK_SOURCE_URL ||
        'https://raw.githubusercontent.com/justabhioffficial/Billstack/main/frontend/public/downloads/Dhanvarya.apk';
      try {
        const apkRes = await fetch(apkUpstreamUrl, {
          method: request.method,
          cf: { cacheTtl: 3600, cacheEverything: true },
        });
        if (!apkRes.ok) {
          return new Response('APK file not available', { status: 502 });
        }
        const apkHeaders = new Headers();
        apkHeaders.set('Content-Type', 'application/vnd.android.package-archive');
        apkHeaders.set('Content-Disposition', 'attachment; filename="Dhanvarya.apk"');
        apkHeaders.set('Cache-Control', 'public, max-age=3600');
        const contentLength = apkRes.headers.get('Content-Length');
        if (contentLength) apkHeaders.set('Content-Length', contentLength);
        addSecurityHeaders(apkHeaders);
        return new Response(request.method === 'HEAD' ? null : apkRes.body, {
          status: 200,
          headers: apkHeaders,
        });
      } catch {
        return new Response('Unable to fetch APK right now', { status: 502 });
      }
    }

    const targetUrl = new URL(incomingUrl.pathname + incomingUrl.search, originBase);

    const forwardHeaders = new Headers();
    for (const [key, value] of request.headers.entries()) {
      if (!HOP_BY_HOP_HEADERS.has(key.toLowerCase())) {
        forwardHeaders.set(key, value);
      }
    }
    const clientIp = request.headers.get('CF-Connecting-IP');
    if (clientIp) {
      forwardHeaders.set('X-Forwarded-For', clientIp);
      forwardHeaders.set('X-Real-IP', clientIp);
    }
    forwardHeaders.set('X-Forwarded-Proto', incomingUrl.protocol.replace(':', ''));

    const hasBody = !['GET', 'HEAD'].includes(request.method.toUpperCase());

    try {
      const upstreamResponse = await fetch(targetUrl.toString(), {
        method: request.method,
        headers: forwardHeaders,
        body: hasBody ? request.body : undefined,
        redirect: 'manual',
      });

      const responseHeaders = new Headers(upstreamResponse.headers);
      // Apply strict edge CORS headers (override any upstream wildcard)
      responseHeaders.delete('Access-Control-Allow-Origin');
      responseHeaders.delete('Access-Control-Allow-Credentials');
      responseHeaders.delete('Access-Control-Allow-Methods');
      responseHeaders.delete('Access-Control-Allow-Headers');
      for (const [k, v] of corsHeaders.entries()) {
        responseHeaders.set(k, v);
      }
      addSecurityHeaders(responseHeaders);

      return new Response(upstreamResponse.body, {
        status: upstreamResponse.status,
        statusText: upstreamResponse.statusText,
        headers: responseHeaders,
      });
    } catch (err) {
      const errHeaders = new Headers(corsHeaders);
      errHeaders.set('Content-Type', 'application/json');
      addSecurityHeaders(errHeaders);
      return new Response(
        JSON.stringify({
          success: false,
          message: 'Backend server is starting up or temporarily unreachable. Please retry in a few seconds.',
          code: 'BACKEND_UNAVAILABLE',
        }),
        { status: 502, headers: errHeaders }
      );
    }
  },
};
