// Network first, so a new build shows up as soon as the phone is online; the cache
// keeps the last copy for use at the range without signal.
const CACHE = 'ballistics-v3';
const SHELL = ['./', 'index.html', 'app.js', 'style.css', 'manifest.webmanifest', 'icon-192.png', 'icon-512.png', 'apple-touch-icon.png', 'bullets.json',
  // The map, so it opens at the range without signal over the imported offline packs (OfflineMaps.kt).
  'maplibre/maplibre-gl.js', 'maplibre/maplibre-gl.css', 'maplibre/pmtiles.js',
  ...['0-255', '256-511', '512-767', '768-1023', '1024-1279', '1280-1535', '8192-8447'].map((r) => `glyphs/NotoSans/${r}.pbf`)];

self.addEventListener('install', (event) => {
  event.waitUntil(caches.open(CACHE).then((cache) => cache.addAll(SHELL)).then(() => self.skipWaiting()));
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys()
      .then((keys) => Promise.all(keys.filter((k) => k !== CACHE).map((k) => caches.delete(k))))
      .then(() => self.clients.claim()),
  );
});

self.addEventListener('fetch', (event) => {
  const request = event.request;
  if (request.method !== 'GET' || new URL(request.url).origin !== self.location.origin) return;
  event.respondWith(
    fetch(request)
      .then((response) => {
        if (response.ok) {
          const copy = response.clone();
          caches.open(CACHE).then((cache) => cache.put(request, copy));
        }
        return response;
      })
      .catch(() => caches.match(request, { ignoreSearch: true }).then((hit) => hit || caches.match('index.html'))),
  );
});
