import React from 'react';
import ReactDOM from 'react-dom/client';
import App from './App';
import './index.css';

// Background self-warming ping to reduce cold-start latency on Render backend
const warmBackend = () => {
  const apiBase =
    (import.meta as any).env?.VITE_API_URL ||
    (import.meta as any).env?.VITE_API_BASE_URL ||
    'https://dhanvarya-api-proxy.justabhiofficial724.workers.dev/api/v1';
  const cleanBase = apiBase.endsWith('/') ? apiBase.slice(0, -1) : apiBase;
  const backendHealthUrl = cleanBase.endsWith('/health') ? cleanBase : `${cleanBase}/health`;
  fetch(backendHealthUrl, { mode: 'no-cors', cache: 'no-cache' }).catch(() => {});
};
warmBackend();
setInterval(warmBackend, 3 * 60 * 1000);

// Register PWA Service Worker immediately in production for reliable installability & offline support
if ('serviceWorker' in navigator && (import.meta as any).env?.PROD) {
  navigator.serviceWorker
    .register('/sw.js', { scope: '/' })
    .then(async (reg) => {
      reg.addEventListener('updatefound', () => {
        const newWorker = reg.installing;
        if (!newWorker) return;
        newWorker.addEventListener('statechange', () => {
          if (newWorker.state === 'installed' && navigator.serviceWorker.controller) {
            newWorker.postMessage({ type: 'SKIP_WAITING' });
          }
        });
      });

      // Register Background Sync / Periodic Sync when supported by the browser
      if ('sync' in reg) {
        window.addEventListener('offline', () => {
          (reg as any).sync?.register('dhanvarya-sync').catch(() => {});
        });
      }
      if ('periodicSync' in reg) {
        try {
          const status = await (navigator as any).permissions?.query?.({ name: 'periodic-background-sync' });
          if (status?.state === 'granted') {
            await (reg as any).periodicSync.register('dhanvarya-cache-refresh', {
              minInterval: 24 * 60 * 60 * 1000,
            });
          }
        } catch {}
      }
    })
    .catch(() => {});

  // Surface safe network-restored event without auto-submitting financial mutations
  navigator.serviceWorker.addEventListener('message', (event) => {
    if (event.data?.type === 'NETWORK_RESTORED') {
      window.dispatchEvent(new CustomEvent('dhanvarya-network-restored'));
    }
  });
}

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>
);
