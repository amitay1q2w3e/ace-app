package dev.prism.android.engine

/**
 * JavaScript that Ace runs inside a hidden page to find the post's video. Written for Ace.
 *
 * It reads only what the page itself loads: the JSON the page fetches (XHR and fetch replies),
 * the JSON embedded in its <script> tags, its <meta> tags and its <video> elements. Every video
 * link it finds is pushed onto window.__aceFound as {url, w, h, br, src}. Ace reads that list
 * with evaluateJavascript, which only ever runs in the main frame.
 */
internal object PageScript {
    const val HOOK = """
(function () {
  if (window.__aceHooked) return;
  window.__aceHooked = true;
  window.__aceFound = window.__aceFound || [];
  window.__aceMeta = window.__aceMeta || {};
  var seen = {};
  var MAX_DEPTH = 40;

  function clean(u) {
    if (typeof u !== 'string') return null;
    u = u.replace(/\\u0026/g, '&').replace(/\\\//g, '/').replace(/&amp;/g, '&');
    if (u.indexOf('//') === 0) u = 'https:' + u;
    if (!/^https?:\/\//i.test(u)) return null;
    if (/bytestart=|byteend=|\.m4s(\?|$)/i.test(u)) return null; // a slice of a stream, not a whole file
    return u;
  }
  function add(url, w, h, br, src) {
    url = clean(url);
    if (!url || seen[url]) return;
    seen[url] = 1;
    if (!h) { var m = /\/(\d{3,4})x(\d{3,4})\//.exec(url); if (m) { w = +m[1]; h = +m[2]; } }
    window.__aceFound.push({ url: url, w: +w || 0, h: +h || 0, br: +br || 0, src: src || '' });
  }
  function meta(k, v) { if (v && !window.__aceMeta[k]) window.__aceMeta[k] = String(v).slice(0, 300); }
  function looksVideo(u) {
    return typeof u === 'string' && /\.(mp4|m4v|mov|webm)(\?|$)|mime_type=video|video\.twimg\.com|\/video\/tos\//i.test(u);
  }

  // Walks any JSON value and picks out the shapes video sites use for their files.
  function walk(o, depth) {
    if (!o || depth > MAX_DEPTH) return;
    if (Array.isArray(o)) { for (var i = 0; i < o.length; i++) walk(o[i], depth + 1); return; }
    if (typeof o !== 'object') return;
    var k;
    // [{url, width, height}] lists of renditions
    if (Array.isArray(o.video_versions)) o.video_versions.forEach(function (v) { if (v) add(v.url, v.width, v.height, 0, 'versions'); });
    // [{content_type, url, bitrate}] lists of variants
    if (Array.isArray(o.variants)) o.variants.forEach(function (v) {
      if (v && (v.content_type || v.contentType || '').indexOf('video/mp4') === 0) add(v.url, 0, 0, v.bitrate, 'variants');
    });
    // HD and SD links named by quality
    ['browser_native_hd_url', 'playable_url_quality_hd', 'hd_src', 'hd_src_no_ratelimit'].forEach(function (n) { if (o[n]) add(o[n], 0, 720, 0, 'hd'); });
    ['browser_native_sd_url', 'playable_url', 'sd_src', 'sd_src_no_ratelimit'].forEach(function (n) { if (o[n]) add(o[n], 0, 360, 0, 'sd'); });
    // A video object with its own size and play address
    if (o.playAddr || o.downloadAddr) {
      var w = o.width, h = o.height;
      [o.playAddr, o.downloadAddr].forEach(function (a) { if (typeof a === 'string') add(a, w, h, o.bitrate, 'play'); });
    }
    if (Array.isArray(o.bitrateInfo)) o.bitrateInfo.forEach(function (b) {
      var p = b && (b.PlayAddr || b.playAddr);
      if (p && Array.isArray(p.UrlList)) p.UrlList.forEach(function (u) { add(u, p.Width, p.Height, b.Bitrate, 'bitrate'); });
    });
    if (o.video_url) add(o.video_url, o.dimensions && o.dimensions.width, o.dimensions && o.dimensions.height, 0, 'video_url');
    if (o.contentUrl && looksVideo(o.contentUrl)) add(o.contentUrl, o.width, o.height, 0, 'ld');
    // Title and picture, when the page has not given them in <meta>
    if (typeof o.caption === 'string') meta('title', o.caption);
    else if (o.caption && typeof o.caption.text === 'string') meta('title', o.caption.text);
    if (typeof o.desc === 'string') meta('title', o.desc);
    if (typeof o.full_text === 'string') meta('title', o.full_text);
    if (typeof o.display_url === 'string') meta('image', o.display_url);
    if (typeof o.thumbnail_url === 'string') meta('image', o.thumbnail_url);
    for (k in o) { if (Object.prototype.hasOwnProperty.call(o, k) && o[k] && typeof o[k] === 'object') walk(o[k], depth + 1); }
  }
  function scanText(t) {
    if (typeof t !== 'string' || t.length < 20 || t.length > 20000000) return;
    var first = t.replace(/^for \(;;\);/, '').trim();
    try { walk(JSON.parse(first), 0); return; } catch (e) {}
    // Several JSON documents, one per line
    first.split('\n').forEach(function (line) {
      line = line.trim();
      if (line.charAt(0) === '{' || line.charAt(0) === '[') { try { walk(JSON.parse(line), 0); } catch (e) {} }
    });
  }

  // Replies the page fetches for itself
  try {
    var open = XMLHttpRequest.prototype.open, send = XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.send = function () {
      var x = this;
      x.addEventListener('load', function () {
        try { if (x.responseType === '' || x.responseType === 'text') scanText(x.responseText); else if (x.responseType === 'json') walk(x.response, 0); } catch (e) {}
      });
      return send.apply(this, arguments);
    };
    XMLHttpRequest.prototype.open = open;
  } catch (e) {}
  try {
    var f = window.fetch;
    if (f) window.fetch = function () {
      return f.apply(this, arguments).then(function (r) {
        try {
          var ct = (r.headers && r.headers.get('content-type')) || '';
          if (/json|javascript|text/i.test(ct)) r.clone().text().then(scanText).catch(function () {});
        } catch (e) {}
        return r;
      });
    };
  } catch (e) {}

  // What is already in the page
  function scanPage() {
    try {
      var d = document;
      var q = function (s) { var el = d.querySelector(s); return el && el.getAttribute('content'); };
      meta('title', q('meta[property="og:title"]') || q('meta[name="twitter:title"]') || d.title);
      meta('image', q('meta[property="og:image"]') || q('meta[name="twitter:image"]'));
      [q('meta[property="og:video:secure_url"]'), q('meta[property="og:video"]'), q('meta[property="og:video:url"]'), q('meta[name="twitter:player:stream"]')]
        .forEach(function (u) { if (u && looksVideo(u)) add(u, 0, 0, 0, 'og'); });
      d.querySelectorAll('script[type="application/json"],script[type="application/ld+json"]').forEach(function (s) {
        if (s.__aceDone) return; s.__aceDone = 1; scanText(s.textContent);
      });
      d.querySelectorAll('video').forEach(function (v) {
        var u = v.currentSrc || v.src;
        if (u && u.indexOf('blob:') !== 0) add(u, v.videoWidth, v.videoHeight, 0, 'video');
        v.querySelectorAll('source').forEach(function (s) { if (s.src && s.src.indexOf('blob:') !== 0) add(s.src, 0, 0, 0, 'video'); });
      });
    } catch (e) {}
  }
  window.__aceScan = scanPage;
  document.addEventListener('DOMContentLoaded', scanPage);
  window.addEventListener('load', scanPage);
})();
"""

    /** Runs a last scan of the page, then returns everything found as JSON. */
    const val COLLECT = """
(function () {
  try { if (window.__aceScan) window.__aceScan(); } catch (e) {}
  return JSON.stringify({ found: window.__aceFound || [], meta: window.__aceMeta || {}, ready: document.readyState });
})();
"""

    /** True when the page asks for a password and shows no video: the site wants a sign-in. */
    const val LOGIN_WALL = "(function(){try{return !!document.querySelector('input[type=password],input[name=password]') && !document.querySelector('video')}catch(e){return false}})()"
}
