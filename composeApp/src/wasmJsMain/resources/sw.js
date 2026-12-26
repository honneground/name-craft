const CACHE_NAME = "namecraft-pwa-v9";
const PRECACHE_URLS = [
  "./",
  "./index.html",
  "./styles.css",
  "./manifest.webmanifest",
  "./composeApp.js",
  "./icon.svg",
  "./icon-192.png",
  "./icon-512.png",
  "./icon-maskable-512.png",
];

// GitHub Pages lets browsers reuse files for ten minutes. Asking the server whether they changed
// makes a deployment visible on the next visit; unchanged files are still not downloaded again.
const fetchCurrent = (req) => fetch(req, { cache: "no-cache" });

self.addEventListener("install", (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) => {
      return cache.addAll(PRECACHE_URLS.map((url) => new Request(url, { cache: "no-cache" }))).catch(() => Promise.resolve());
    }).then(() => self.skipWaiting())
  );
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(
        keys
          .filter((key) => key !== CACHE_NAME)
          .map((key) => caches.delete(key))
      )
    ).then(() => self.clients.claim())
  );
});

self.addEventListener("fetch", (event) => {
  const req = event.request;
  if (req.method !== "GET") return;
  const url = new URL(req.url);
  if (url.origin !== self.location.origin) return;
  // Only the server knows its version. A copy from the cache would say that all is up to date.
  if (url.pathname.endsWith("/version.json")) return;

  // Network-first for navigation so new deployments are picked up promptly,
  // falling back to cached index.html when offline.
  if (req.mode === "navigate") {
    event.respondWith(
      fetchCurrent(req)
        .then((res) => {
          const clone = res.clone();
          caches.open(CACHE_NAME).then((cache) => cache.put("./index.html", clone));
          return res;
        })
        .catch(() => caches.match("./index.html"))
    );
    return;
  }

  // Same for files whose name stays the same across deployments: serving an old composeApp.js
  // from cache would pin users to the version they first visited.
  if (!/[0-9a-f]{16,}/.test(url.pathname)) {
    event.respondWith(
      fetchCurrent(req)
        .then((res) => {
          if (res && res.status === 200 && res.type === "basic") {
            const clone = res.clone();
            caches.open(CACHE_NAME).then((cache) => cache.put(req, clone));
          }
          return res;
        })
        .catch(() => caches.match(req).then((cached) => cached || Response.error()))
    );
    return;
  }

  // Cache-first for content-hashed files (Wasm), which never change under the same name.
  event.respondWith(
    caches.match(req).then((cached) => {
      if (cached) return cached;
      return fetch(req).then((res) => {
        if (res && res.status === 200 && res.type === "basic") {
          const clone = res.clone();
          caches.open(CACHE_NAME).then((cache) => cache.put(req, clone));
        }
        return res;
      });
    })
  );
});
