// Ace Web private service worker: cache the app shell only.
// API and downloads always go to the network (never cached).
const CACHE = "ace-web-v9";
const SHELL = ["/", "/index.html", "/style.css?v=1.7.0", "/app.js?v=1.7.0",
               "/boot-guard.js?v=1.7.0", "/manifest.webmanifest", "/icon.svg", "/icon-180.png", "/icon-192.png", "/icon-512.png"];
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
    }).catch(async () => {
      const hit = await caches.match(e.request);
      if (hit) return hit;
      if (e.request.mode === "navigate") {
        const shell = await caches.match("/index.html");
        if (shell) return shell;  // cached shell, never a blank page
      }
      return new Response("Ace is offline. Reconnect (Tailscale/Wi-Fi) and reload.",
        { status: 503, headers: { "Content-Type": "text/plain; charset=utf-8" } });
    })
  );
});
