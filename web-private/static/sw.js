// Ace Web private service worker: cache the app shell only.
// API and downloads always go to the network (never cached).
const CACHE = "ace-web-v8";
const SHELL = ["/", "/index.html", "/style.css?v=1.6.3", "/app.js?v=1.6.3",
               "/boot-guard.js?v=1.6.3", "/manifest.webmanifest", "/icon.svg"];
self.addEventListener("install", (e) => {
  e.waitUntil(caches.open(CACHE).then((c) => c.addAll(SHELL)));
  self.skipWaiting();
});
self.addEventListener("activate", (e) => {
  e.waitUntil(caches.keys().then((keys) =>
    Promise.all(keys.filter((k) => k !== CACHE).map((k) => caches.delete(k)))));
  self.clients.claim();
});
self.addEventListener("fetch", (e) => {
  const url = new URL(e.request.url);
  // Never cache: cross-origin, API, media, cover art, thumb proxy.
  if (e.request.method !== "GET" ||
      url.origin !== self.location.origin ||
      url.pathname.startsWith("/api/") ||
      url.pathname.startsWith("/download/") ||
      url.pathname.startsWith("/stream/") ||
      url.pathname.startsWith("/cover/") ||
      url.pathname === "/thumb") return;
  e.respondWith(
    fetch(e.request).then((res) => {
      const copy = res.clone();
      caches.open(CACHE).then((c) => c.put(e.request, copy));
      return res;
    }).catch(() => caches.match(e.request))
  );
});
