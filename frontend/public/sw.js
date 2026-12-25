// Dhanvarya PWA Service Worker
// Provides offline navigation fallback, static asset caching, safe network-restore sync messaging,
// periodic static-shell refresh, and Web Push notification handling.
// SECURITY: NEVER caches private financial API responses, auth tokens, or silently submits expenses.
const CACHE_NAME = 'dhanvarya-v5.4.0';
const STATIC_ASSETS = [
  '/',
  '/index.html',
  '/offline.html',
  '/manifest.json',
  '/logo.png',
  '/icon-192.png',
  '/icon-512.png',
];

const BYPASS_PATTERNS = [
  '/api/',
  '/.well-known/',
  '/downloads/',
  'workers.dev',
  'onrender.com',
  'firebase',
  'googleapis.com',
  'razorpay',
];

function shouldBypass(url) {
  return BYPASS_PATTERNS.some((pattern) => url.includes(pattern));
}

function isSameOriginPath(target) {
  if (typeof target !== 'string') return false;
  return target.startsWith('/') && !target.startsWith('//');
}

async function refreshStaticShell() {
  const cache = await caches.open(CACHE_NAME);
  await Promise.allSettled(
    STATIC_ASSETS.map((url) => cache.add(new Request(url, { cache: 'reload' })))
  );
}

// Install: pre-cache app shell assets resiliently
self.addEventListener('install', (event) => {
  event.waitUntil(refreshStaticShell());
  self.skipWaiting();
});

// Activate: remove stale caches and take control immediately
self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) => Promise.all(keys.filter((key) => key !== CACHE_NAME).map((key) => caches.delete(key))))
      .then(() => self.clients.claim())
  );
});

// Client message channel (e.g. instant SW update activation)
self.addEventListener('message', (event) => {
  if (event.data && event.data.type === 'SKIP_WAITING') {
    self.skipWaiting();
  }
  if (event.data && event.data.type === 'REFRESH_STATIC_CACHE') {
    event.waitUntil(refreshStaticShell());
  }
});

// Fetch interception: offline fallback for navigations + SWR for static same-origin assets
self.addEventListener('fetch', (event) => {
  const req = event.request;
  if (req.method !== 'GET' || !req.url.startsWith('http')) return;
  if (shouldBypass(req.url)) return;

  // Navigation requests: network-first, fallback to cached route or /offline.html
  if (req.mode === 'navigate') {
    event.respondWith(
      fetch(req)
        .then((res) => {
          if (res && res.status === 200) {
            const clone = res.clone();
            caches.open(CACHE_NAME).then((cache) => cache.put(req, clone));
          }
          return res;
        })
        .catch(() =>
          caches.match(req).then((cached) => cached || caches.match('/offline.html'))
        )
    );
    return;
  }

  // Same-origin static assets: stale-while-revalidate for fast repeat loads
  if (new URL(req.url).origin === self.location.origin) {
    event.respondWith(
      caches.match(req).then((cached) => {
        const networkFetch = fetch(req)
          .then((res) => {
            if (res && res.status === 200 && res.type === 'basic') {
              const clone = res.clone();
              caches.open(CACHE_NAME).then((cache) => cache.put(req, clone));
            }
            return res;
          })
          .catch(() => cached);
        return cached || networkFetch;
      })
    );
  }
});

// Background Sync API: notify open tabs when connectivity returns.
// Financial safety: NEVER silently replays or auto-submits financial mutations in the background.
self.addEventListener('sync', (event) => {
  if (event.tag === 'dhanvarya-sync') {
    event.waitUntil(
      self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((clients) => {
        clients.forEach((client) => {
          client.postMessage({ type: 'NETWORK_RESTORED', timestamp: Date.now() });
        });
      })
    );
  }
});

// Periodic Background Sync API: safely refreshes ONLY public static shell assets
self.addEventListener('periodicsync', (event) => {
  if (event.tag === 'dhanvarya-cache-refresh') {
    event.waitUntil(refreshStaticShell());
  }
});

// Push Notifications API: renders server-sent push notifications cleanly
self.addEventListener('push', (event) => {
  let payload = {
    title: 'Dhanvarya',
    body: 'You have a new update in your expense workspace.',
    url: '/dashboard',
  };

  if (event.data) {
    try {
      const parsed = event.data.json();
      payload = {
        title: typeof parsed.title === 'string' && parsed.title.trim() ? parsed.title : payload.title,
        body: typeof parsed.body === 'string' && parsed.body.trim() ? parsed.body : payload.body,
        url: isSameOriginPath(parsed.url) ? parsed.url : '/dashboard',
      };
    } catch {
      const text = event.data.text();
      if (text && text.trim()) payload.body = text.trim();
    }
  }

  event.waitUntil(
    self.registration.showNotification(payload.title, {
      body: payload.body,
      icon: '/icon-192.png',
      badge: '/icon-192.png',
      tag: 'dhanvarya-notification',
      data: { url: payload.url },
    })
  );
});

// Notification click: focus an existing Dhanvarya tab or open a new window to a safe same-origin path
self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const targetPath = isSameOriginPath(event.notification.data?.url)
    ? event.notification.data.url
    : '/dashboard';
  const targetUrl = new URL(targetPath, self.location.origin).href;

  event.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((windowClients) => {
      for (const client of windowClients) {
        if (new URL(client.url).origin === self.location.origin && 'focus' in client) {
          client.navigate?.(targetUrl);
          return client.focus();
        }
      }
      if (self.clients.openWindow) {
        return self.clients.openWindow(targetUrl);
      }
    })
  );
});
