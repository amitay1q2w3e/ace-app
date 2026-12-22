"use strict";
/* Ace Web (private) — single-user iPhone PWA client.
   Plain choices first; exact formats under More options.
   Local-only storage: quality, recents, presets, playback positions.
   The access token is NEVER stored here (HttpOnly cookie only). */
const $ = (id) => document.getElementById(id);
/* Stale cached index.html + new app.js must never blank the app:
   bind only if the element exists in this HTML version. */
const on = (id, ev, fn) => { const el = $(id); if (el) el.addEventListener(ev, fn); };
const store = {
  get(k, d) { try { const v = localStorage.getItem("ace." + k); return v == null ? d : JSON.parse(v); } catch { return d; } },
  set(k, v) { try { localStorage.setItem("ace." + k, JSON.stringify(v)); } catch {} },
  del(k) { try { localStorage.removeItem("ace." + k); } catch {} },
};
const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (c) =>
  ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const fmtBytes = (n) => {
  if (!n) return "";
  const u = ["B", "KB", "MB", "GB", "TB"]; let i = 0;
  while (n >= 1024 && i < u.length - 1) { n /= 1024; i++; }
  return (i === 0 ? n : n.toFixed(n >= 100 ? 0 : 1)) + " " + u[i];
};
const fmtDuration = (s) => {
  if (!s) return "";
  s = Math.round(s);
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), x = s % 60;
  return h ? `${h}:${String(m).padStart(2, "0")}:${String(x).padStart(2, "0")}`
           : `${m}:${String(x).padStart(2, "0")}`;
};
const fmtLeft = (expiresAt) => {
  const left = expiresAt - Date.now() / 1000;
  if (left <= 0) return "expiring now";
  if (left < 3600) return `auto-deletes in ${Math.max(1, Math.round(left / 60))} min`;
  if (left < 86400) return `auto-deletes in ${Math.round(left / 3600)} h`;
  return `auto-deletes in ${Math.round(left / 86400)} d`;
};
const hostOf = (url) => { try { return new URL(url).hostname.replace(/^www\./, ""); } catch { return ""; } };
/* Thumbnails go through the same-origin /thumb proxy (hotlinked
   cross-origin thumbs rendered as broken "?" on iOS). Server already
   proxies job thumbnails; search/analyze results are wrapped here. */
const thumbSrc = (url) => {
  if (!url) return "";
  if (url.startsWith("/")) return url;  // /cover/..., /thumb?...
  const https = url.replace(/^http:\/\//i, "https://");
  return /^https:\/\//i.test(https)
    ? "/thumb?u=" + encodeURIComponent(https) : "";
};
/* Broken thumb -> hide it, reveal the fallback icon beside it. */
document.addEventListener("error", (e) => {
  const img = e.target;
  if (!(img instanceof HTMLImageElement) || !img.dataset.thumbFallback) return;
  img.hidden = true;
  const icon = img.nextElementSibling;
  if (icon && icon.classList.contains("job-icon")) icon.hidden = false;
}, true);
const extractUrls = (text) =>
  (String(text || "").match(/https?:\/\/[^\s<>"']+/gi) || [])
    .map((u) => u.replace(/[),.;]+$/, ""));

const classifyInput = (text) => {
  const t = String(text || "").trim();
  if (/open\.spotify\.com\/(intl-[a-z-]+\/)?(playlist|album)\//i.test(t) ||
      /(youtube\.com|music\.youtube\.com)\/playlist\?[^#]*\blist=/i.test(t) ||
      (/list=/i.test(t) && /youtube\.com|youtu\.be/i.test(t)))
    return { kind: "playlist", url: extractUrls(t)[0] || t };
  const urls = extractUrls(t);
  if (urls.length) return { kind: "url", urls };
  return { kind: "query", query: t.replace(/\s+/g, " ") };
};

let quality = store.get("quality", "best");
let audioFormat = store.get("audioFormat", "m4a");
let subLang = store.get("subLang", "en");
let analyzed = null;          // last /api/analyze result for current link
let jobs = [];
let libraryItems = [];
let playlists = [];
let searchResults = [];
let settings = null;
let pollTimer = null;
let toastTimer = null;
const toastedReady = new Set();
let currentTab = "download";
let mode = store.get("mode", "simple") === "all" ? "all" : "simple";

/* Signature Y motion states: idle / open (paste) / working (orbit) / done (check) */
let yTimer = null;
function setY(state, holdMs) {
  const el = $("signatureY");
  if (!el) return;
  el.classList.remove("y-open", "y-working", "y-done");
  if (state) el.classList.add("y-" + state);
  clearTimeout(yTimer);
  if (holdMs) yTimer = setTimeout(() => setY(jobs.some(
    (j) => j.status === "queued" || j.status === "running") ? "working" : ""), holdMs);
}
function confetti() {
  if (matchMedia("(prefers-reduced-motion: reduce)").matches) return;
  const colors = ["#ff6b4a", "#ffb020", "#3ddc97", "#7ab8ff"];
  for (let i = 0; i < 26; i++) {
    const d = document.createElement("div");
    d.className = "confetti";
    d.style.background = colors[i % colors.length];
    document.body.appendChild(d);
    const angle = Math.random() * Math.PI * 2, dist = 90 + Math.random() * 170;
    d.animate([
      { transform: "translate(0,0) rotate(0deg)", opacity: 1 },
      { transform: `translate(${Math.cos(angle) * dist}px, ${Math.sin(angle) * dist + 190}px) rotate(${Math.random() * 560 - 280}deg)`, opacity: 0 },
    ], { duration: 950 + Math.random() * 450, easing: "cubic-bezier(.17,.84,.44,1)" })
      .onfinish = () => d.remove();
  }
}
function toast(msg) {
  const t = $("toast"); if (!t) return;
  t.textContent = msg; t.hidden = false;
  requestAnimationFrame(() => t.classList.add("show"));
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => {
    t.classList.remove("show");
    setTimeout(() => { t.hidden = true; }, 220);
  }, 2600);
}

/* ---------------- API ---------------- */
class ApiError extends Error { constructor(msg, status) { super(msg); this.status = status; } }
async function api(path, options = {}) {
  let res;
  try {
    res = await fetch(path, {
      headers: { "Content-Type": "application/json" },
      credentials: "same-origin", ...options,
    });
  } catch {
    throw new ApiError("No connection to your Ace server. Check Tailscale / Wi-Fi and try again.", 0);
  }
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new ApiError(data.error || ("Error " + res.status), res.status);
  return data;
}
function sessionExpired() {
  stopPolling();
  showLogin("Your session expired. Enter your token again — your link and choices are kept.");
}

/* ---------------- Views / tabs ---------------- */
function hideBootLoading() { if ($("bootLoading")) $("bootLoading").hidden = true; }
function showLogin(message) {
  hideBootLoading();
  if ($("loginView")) $("loginView").hidden = false;
  if ($("appView")) $("appView").hidden = true;
  if ($("tabbar")) $("tabbar").hidden = true;
  if ($("lockBtn")) $("lockBtn").hidden = true;
  if (message && $("loginIntro")) $("loginIntro").textContent = message;
}
function showApp() {
  hideBootLoading();
  if ($("loginView")) $("loginView").hidden = true;
  if ($("appView")) $("appView").hidden = false;
  if ($("tabbar")) $("tabbar").hidden = false;
  if ($("lockBtn")) $("lockBtn").hidden = false;
}
function switchTab(name) {
  if (document.startViewTransition &&
      !matchMedia("(prefers-reduced-motion: reduce)").matches &&
      currentTab !== name) {
    document.startViewTransition(() => switchTabNow(name));
    return;
  }
  switchTabNow(name);
}
function switchTabNow(name) {
  currentTab = name;
  document.querySelectorAll(".tab").forEach((b) =>
    b.setAttribute("aria-current", b.dataset.tab === name ? "page" : "false"));
  ["download", "queue", "library", "music", "settings"].forEach((t) =>
    { $("tab-" + t).hidden = t !== name; });
  if (name === "queue") refreshJobs();
  if (name === "library" || name === "music") { refreshLibrary(); refreshPlaylists(); }
  window.scrollTo({ top: 0 });
}
document.querySelectorAll(".tab").forEach((b) =>
  b.addEventListener("click", () => switchTab(b.dataset.tab)));

/* ---------------- Login ---------------- */
on("toggleToken", "click", () => {
  const input = $("token");
  const show = input.type === "password";
  input.type = show ? "text" : "password";
  $("toggleToken").textContent = show ? "Hide" : "Show";
  $("toggleToken").setAttribute("aria-label", show ? "Hide token" : "Show token");
});
async function login() {
  $("loginError").textContent = "";
  const token = $("token").value.trim();
  if (!token) { $("loginError").textContent = "Paste your access token first."; return; }
  $("loginBtn").disabled = true;
  $("loginBtn").textContent = "Unlocking…";
  try {
    await api("/api/login", { method: "POST", body: JSON.stringify({ token }) });
    $("token").value = "";
    await enterApp();
    toast("Welcome back to Ace");
  } catch (e) {
    $("loginError").textContent = e.status === 401
      ? "That token didn’t match. Check for extra spaces and try again."
      : e.message;
  } finally {
    $("loginBtn").disabled = false;
    $("loginBtn").textContent = "Unlock Ace";
  }
}
on("loginBtn", "click", login);
on("token", "keydown", (e) => { if (e.key === "Enter") login(); });
on("lockBtn", "click", async () => {
  await api("/api/logout", { method: "POST", body: "{}" }).catch(() => {});
  showLogin("Locked. Enter your token to use Ace again.");
});

/* ---------------- Simple / All features ---------------- */
const QUALITY_LABELS = {
  best: ["Best quality", " · MP4"],
  smaller: ["Smaller file", " · up to 720p · MP4"],
  audio: ["Audio only", " · M4A/MP3"],
};
function applyMode(next) {
  mode = next === "all" ? "all" : "simple";
  store.set("mode", mode);
  document.body.dataset.mode = mode;
  document.querySelectorAll("[data-mode]").forEach((b) =>
    b.setAttribute("aria-checked", b.dataset.mode === mode ? "true" : "false"));
  if (mode === "all") document.body.classList.remove("quality-open");
  syncGoLabel();
}
document.querySelectorAll("[data-mode]").forEach((b) =>
  b.addEventListener("click", () => {
    applyMode(b.dataset.mode);  // no toast: it overlapped the sticky button
  }));
on("qualitySummary", "click", () => {
  const open = document.body.classList.toggle("quality-open");
  $("qualitySummary").setAttribute("aria-expanded", String(open));
  $("qualitySummary").querySelector(".change-label").textContent = open ? "Done" : "Change";
});
function syncGoLabel() {
  const btn = $("go");
  if (!btn || btn.disabled) return;
  const input = classifyInput($("url").value);
  const urls = input.urls || [];
  if (input.kind === "playlist") btn.textContent = "Load playlist";
  else if (input.kind === "query") btn.textContent = input.query ? "Search" : "Paste a link or search";
  else if (!urls.length) btn.textContent = "Paste a link or search";
  else if (urls.length > 1) btn.textContent = `Download ${urls.length} links`;
  else if (quality === "audio") btn.textContent = "Download audio";
  else if (quality === "smaller") btn.textContent = "Download · Smaller file";
  else btn.textContent = "Download · Best quality";
}
on("tripBtn", "click", () => {
  setQuality("smaller");
  $("subtitlesToggle").checked = true;
  $("subtitleLangRow").hidden = false;
  toast("Trip mode: smaller file + subtitles. Tap Keep in Library after.");
  syncGoLabel();
});
document.querySelectorAll("[data-goto]").forEach((b) =>
  b.addEventListener("click", () => {
    if (b.dataset.gotoQuality) setQuality(b.dataset.gotoQuality);
    switchTab(b.dataset.goto);
    if (b.dataset.goto === "download") $("url").focus();
  }));

/* ---------------- Link input ---------------- */
function syncUrlUi() {
  if (!$("url")) return;
  const urls = extractUrls($("url").value);
  if ($("clearUrl")) $("clearUrl").hidden = !$("url").value;
  if ($("openLinkBtn")) $("openLinkBtn").hidden = urls.length !== 1;
  const hint = $("urlHint");
  if (!hint) { syncGoLabel(); return; }
  if (urls.length > 1) {
    hint.textContent = `${urls.length} links — Ace will queue them all, one by one.`;
    hint.hidden = false;
  } else if (urls.length === 1) {
    hint.textContent = classifyInput($("url").value).kind === "playlist"
      ? "Playlist link — tap Load playlist" : `Link from ${hostOf(urls[0])}`;
    hint.hidden = false;
  } else if ($("url").value.trim().length >= 2) {
    hint.textContent = "Search YouTube + SoundCloud";
    hint.hidden = false;
  } else hint.hidden = true;
  if (analyzed && analyzed.url !== urls[0]) {
    analyzed = null;
    if ($("analyzeCard")) $("analyzeCard").hidden = true;
    if ($("formatWrap")) $("formatWrap").hidden = true;
  }
  syncGoLabel();
}
on("url", "input", () => { $("urlError").textContent = ""; syncUrlUi(); });
on("clearUrl", "click", () => {
  $("url").value = ""; analyzed = null;
  $("analyzeCard").hidden = true; $("formatWrap").hidden = true;
  syncUrlUi(); $("url").focus();
});
on("openLinkBtn", "click", () => {
  const [url] = extractUrls($("url").value);
  if (url) window.open(url, "_blank", "noopener");
});
on("pasteBtn", "click", async () => {
  $("urlError").textContent = "";
  try {
    const text = await navigator.clipboard.readText();
    if (!text.trim()) { $("urlError").textContent = "Clipboard is empty — copy a link first."; return; }
    $("url").value = text.trim();
    syncUrlUi();
    const urls = extractUrls(text);
    setY("open", 1600);
    toast(urls.length ? "Link pasted" : "Pasted — no link found in that text");
    if (urls.length === 1) analyze();
  } catch {
    $("url").focus();
    $("clipHint").textContent = "Safari needs your OK to read the clipboard. Long-press the box above and tap Paste.";
    $("clipHint").hidden = false;
  }
});
async function offerClipboard() {
  if (!store.get("offerClipboard", true)) return;
  if ($("url").value.trim()) return;
  try {
    const perm = await navigator.permissions.query({ name: "clipboard-read" });
    if (perm.state !== "granted") return;
    const text = await navigator.clipboard.readText();
    const [url] = extractUrls(text);
    if (!url) return;
    const hint = $("clipHint");
    hint.innerHTML = `Link on your clipboard from <strong>${esc(hostOf(url))}</strong> — ` +
      `<button type="button" class="text-btn" id="useClip">Use it</button>`;
    hint.hidden = false;
    on("useClip", "click", () => {
      $("url").value = url; hint.hidden = true; syncUrlUi(); analyze();
    });
  } catch { /* clipboard permission unavailable: stay quiet */ }
}

/* ---------------- Quality / options ---------------- */
function setQuality(q) {
  quality = q; store.set("quality", q);
  document.querySelectorAll(".choice").forEach((b) =>
    b.setAttribute("aria-checked", b.dataset.quality === q ? "true" : "false"));
  if ($("audioFormatRow")) $("audioFormatRow").hidden = q !== "audio";
  const [title, sub] = QUALITY_LABELS[q] || QUALITY_LABELS.best;
  if ($("qualitySummaryTitle")) $("qualitySummaryTitle").textContent = title;
  if ($("qualitySummarySub")) $("qualitySummarySub").textContent = sub;
  if (mode === "simple" && $("qualitySummary")) {
    document.body.classList.remove("quality-open");
    $("qualitySummary").setAttribute("aria-expanded", "false");
    const lbl = $("qualitySummary").querySelector(".change-label");
    if (lbl) lbl.textContent = "Change";
  }
  syncGoLabel();
}
document.querySelectorAll(".choice").forEach((b) =>
  b.addEventListener("click", () => setQuality(b.dataset.quality)));
function setSeg(selector, attr, value) {
  document.querySelectorAll(selector).forEach((b) =>
    b.setAttribute("aria-checked", b.dataset[attr] === value ? "true" : "false"));
}
document.querySelectorAll("[data-audio-format]").forEach((b) =>
  b.addEventListener("click", () => {
    audioFormat = b.dataset.audioFormat; store.set("audioFormat", audioFormat);
    setSeg("[data-audio-format]", "audioFormat", audioFormat);
  }));
document.querySelectorAll("[data-sub-lang]").forEach((b) =>
  b.addEventListener("click", () => {
    subLang = b.dataset.subLang; store.set("subLang", subLang);
    setSeg("[data-sub-lang]", "subLang", subLang);
  }));
on("moreBtn", "click", () => {
  const open = $("moreOptions").hidden;
  $("moreOptions").hidden = !open;
  $("moreBtn").setAttribute("aria-expanded", String(open));
  $("moreBtn").textContent = open ? "Fewer options" : "More options";
});
on("subtitlesToggle", "change", (e) => {
  $("subtitleLangRow").hidden = !e.target.checked;
});

/* Presets (local only) */
function renderPresets() {
  const presets = store.get("presets", []);
  $("presetRow").innerHTML = presets.map((p, i) =>
    `<button type="button" class="secondary small-btn" data-preset="${i}">${esc(p.name)}</button>`).join("");
  document.querySelectorAll("[data-preset]").forEach((b) =>
    b.addEventListener("click", () => {
      const p = presets[Number(b.dataset.preset)];
      if (!p) return;
      setQuality(p.quality);
      audioFormat = p.audioFormat || "m4a";
      setSeg("[data-audio-format]", "audioFormat", audioFormat);
      $("subtitlesToggle").checked = !!p.subtitles;
      $("subtitleLangRow").hidden = !p.subtitles;
      toast(`Preset “${p.name}” applied`);
    }));
}
on("savePresetBtn", "click", () => {
  const name = prompt("Preset name", quality === "audio" ? "Music" : "My preset");
  if (!name) return;
  const presets = store.get("presets", []).filter((p) => p.name !== name).slice(-5);
  presets.push({ name: name.slice(0, 24), quality, audioFormat,
                 subtitles: $("subtitlesToggle").checked });
  store.set("presets", presets);
  renderPresets();
  toast("Preset saved on this iPhone");
});

/* ---------------- Analyze ---------------- */
async function analyze() {
  const [url] = extractUrls($("url").value);
  $("urlError").textContent = "";
  if (!url) { $("urlError").textContent = "Paste a link first, then tap Check link."; return; }
  const btn = $("analyzeBtn");
  btn.disabled = true; btn.textContent = "Checking…";
  try {
    const info = await api("/api/analyze", { method: "POST", body: JSON.stringify({ url }) });
    analyzed = { ...info, url };
    setY("open", 1600);
    $("analyzeTitle").textContent = info.title || "Link looks good";
    const bits = [info.site, info.uploader,
      info.duration ? fmtDuration(info.duration) : ""].filter(Boolean);
    $("analyzeSub").textContent = bits.join(" · ");
    const thumb = $("analyzeThumb");
    if (info.thumbnail) { thumb.src = thumbSrc(info.thumbnail); thumb.hidden = false; }
    else thumb.hidden = true;
    $("analyzeCard").hidden = false;
    const sel = $("formatSelect");
    sel.innerHTML = `<option value="">Automatic (${quality === "audio" ? "best audio" : "best MP4"})</option>` +
      info.formats.map((f) => {
        const label = f.audio_only
          ? `Audio · ${f.ext.toUpperCase()}${f.size_bytes ? " · " + fmtBytes(f.size_bytes) : ""}`
          : `${f.height ? f.height + "p" : f.ext.toUpperCase()}${f.fps > 30 ? " " + Math.round(f.fps) + "fps" : ""}` +
            ` · ${f.ext.toUpperCase()} · ${f.vcodec}${f.size_bytes ? " · ~" + fmtBytes(f.size_bytes) : ""}`;
        return `<option value="${esc(f.format_id)}">${esc(label)}</option>`;
      }).join("");
    $("formatWrap").hidden = !info.formats.length;
  } catch (e) {
    if (e.status === 401) return sessionExpired();
    $("urlError").textContent = e.message;
  } finally {
    btn.disabled = false; btn.textContent = "Check link";
  }
}
on("analyzeBtn", "click", analyze);

/* ---------------- Recents ---------------- */
function pushRecent(url) {
  const recents = store.get("recents", []).filter((r) => r.url !== url);
  recents.unshift({ url, quality, at: Date.now() });
  store.set("recents", recents.slice(0, 5));
  renderRecents();
}
function renderRecents() {
  const recents = store.get("recents", []);
  $("recentCard").hidden = !recents.length;
  $("recentList").innerHTML = recents.map((r, i) =>
    `<li><button type="button" class="recent-btn" data-recent="${i}">
       ${esc(hostOf(r.url) || r.url)}
       <span class="muted">${esc(r.url)}</span>
     </button></li>`).join("");
  document.querySelectorAll("[data-recent]").forEach((b) =>
    b.addEventListener("click", () => {
      const r = recents[Number(b.dataset.recent)];
      $("url").value = r.url;
      if (r.quality) setQuality(r.quality);
      syncUrlUi(); analyze();
      window.scrollTo({ top: 0, behavior: "smooth" });
    }));
}
on("clearRecent", "click", () => { store.del("recents"); renderRecents(); });

/* ---------------- Submit / queue ---------------- */
async function submit() {
  const input = classifyInput($("url").value);
  if (input.kind === "playlist") return loadPlaylist(input.url);
  if (input.kind === "query") return runSearch();
  const urls = input.urls;
  $("urlError").textContent = "";
  if (!urls.length) {
    $("urlError").textContent = $("url").value.trim()
      ? "That doesn’t look like a link. Paste the full https:// link."
      : "Paste a link first — or share one here with “Save with Ace”.";
    $("url").focus();
    return;
  }
  const btn = $("go");
  btn.disabled = true;
  btn.textContent = urls.length > 1 ? `Queueing ${urls.length} links…` : "Starting…";
  let started = 0;
  for (const url of urls) {
    const useAnalyzed = analyzed && analyzed.url === url;
    try {
      await api("/api/jobs", { method: "POST", body: JSON.stringify({
        url, quality,
        format_id: useAnalyzed ? $("formatSelect").value : "",
        subtitles: $("subtitlesToggle").checked,
        subtitle_langs: subLang, audio_format: audioFormat,
        title: useAnalyzed ? analyzed.title : "",
        thumbnail: useAnalyzed ? analyzed.thumbnail : "",
        duration: useAnalyzed ? analyzed.duration : 0,
        uploader: useAnalyzed ? analyzed.uploader : "",
      }) });
      started++;
      pushRecent(url);
    } catch (e) {
      if (e.status === 401) { btn.disabled = false; syncGoLabel(); return sessionExpired(); }
      $("urlError").textContent = e.message;
      break;
    }
  }
  btn.disabled = false;
  syncGoLabel();
  if (started) {
    setY("working");
    toast(started > 1 ? `${started} downloads queued` : "Download started");
    switchTab("queue");
    startPolling();
  }
}
on("go", "click", submit);

const STAGE_LABELS = ["Checking link", "Downloading", "Preparing file", "Ready"];
const STAGE_KEYS = ["checking", "downloading", "preparing", "ready"];
function stepperHtml(job) {
  const idx = job.status === "done" ? 3 : STAGE_KEYS.indexOf(job.stage || "checking");
  return `<ol class="stepper" aria-label="Progress: ${STAGE_LABELS[idx]}">` +
    STAGE_LABELS.map((label, i) =>
      `<li class="${i < idx ? "done" : i === idx ? "now" : ""}">${label}</li>`).join("") +
    "</ol>";
}
function suggestionFor(error) {
  const e = (error || "").toLowerCase();
  if (e.includes("bot-check") || e.includes("not a bot")) return "YouTube is bot-checking the server right now. Wait a bit and retry, or try SoundCloud.";
  if (e.includes("ffmpeg")) return "The server’s ffmpeg is unavailable, so converting/merging can’t finish. Try again later.";
  if (e.includes("drm")) return "This one is DRM-protected, so Ace can’t save it — try another source for the same video.";
  if (e.includes("age-restricted")) return "This video is age-restricted and needs a signed-in account. Ace never uses login cookies.";
  if (e.includes("private")) return "That video is private — try a public link.";
  if (e.includes("login")) return "It needs a login. Ace never uses login cookies — try a public link.";
  if (e.includes("unsupported") || e.includes("can’t save from that site") || e.includes("can't save from that site")) return "Try the original video page link instead of a share/short link.";
  if (e.includes("unavailable")) return "The video is unavailable or was removed. Check the link opens in Safari.";
  if (e.includes("full") || e.includes("quota")) return "The server disk is full. Delete old Library files or wait for auto-delete.";
  return "Check the link opens in Safari, then try again. Smaller file or Audio only sometimes works when Best fails.";
}
function shortError(error) {
  const e = (error || "").trim();
  if (!e) return "Try again, or try a different link.";
  if (/unsupported|can.t save from that site/i.test(e))
    return "Ace can’t save from that site yet. Try the original video page link.";
  if (/bot-check|not a bot/i.test(e))
    return "YouTube is bot-checking the server. Wait a bit and retry, or try SoundCloud.";
  const clean = e.replace(/^Download failed:\s*/i, "").replace(/yt-dlp/gi, "Ace");
  const first = clean.split(/(?<=[.!?])\s/)[0];
  return first.length > 140 ? first.slice(0, 137) + "…" : first;
}
function jobCard(job, context) {
  const title = job.title || job.filename || hostOf(job.url || "") || "Download";
  const active = job.status === "queued" || job.status === "running";
  const chip = job.status === "done" ? "Ready"
    : job.status === "paused" ? "Paused"
    : job.status === "queued" ? "Waiting"
    : job.status === "running" ? (STAGE_LABELS[STAGE_KEYS.indexOf(job.stage)] || "Working")
    : job.status === "cancelled" ? "Cancelled" : "Failed";
  const ext = (job.filename || "").match(/\.([a-z0-9]{2,5})$/i);
  const meta = job.status === "done" ? [
    ext ? ext[1].toUpperCase() : (job.media_type === "audio" ? "Audio" : "Video"),
    job.duration ? fmtDuration(job.duration) : "",
    job.size_bytes ? fmtBytes(job.size_bytes) : "",
    job.kept ? "Kept" : fmtLeft(job.expires_at),
  ].filter(Boolean).join(" · ") : [
    job.media_type === "audio" ? "Audio" : "Video",
    job.quality === "best" ? "Best" : job.quality === "smaller" ? "Smaller" : "",
    job.duration ? fmtDuration(job.duration) : "",
  ].filter(Boolean).join(" · ");
  let body = "";
  if (job.status === "paused") {
    const known = job.progress > 0;
    body = stepperHtml(job) +
      `<div class="bar" role="progressbar" aria-valuemin="0" aria-valuemax="100"
         ${known ? `aria-valuenow="${Math.round(job.progress)}"` : ""}>
         <div class="bar-fill" style="width:${known ? job.progress : 4}%"></div></div>
       <div class="progress-line"><span>Paused — what downloaded so far is kept.</span>
       <span>${known ? Math.round(job.progress) + "%" : ""}</span></div>
       <div class="job-actions">
         <button type="button" class="secondary small-btn" data-act="resume" data-id="${job.id}">Resume</button>
         <button type="button" class="secondary small-btn" data-act="cancel" data-id="${job.id}">Cancel</button>
       </div>`;
  } else if (active) {
    const known = job.stage === "downloading" && job.progress > 0;
    body = stepperHtml(job) +
      `<div class="bar${known ? "" : " indeterminate"}" role="progressbar"
         aria-valuemin="0" aria-valuemax="100" ${known ? `aria-valuenow="${Math.round(job.progress)}"` : ""}>
         <div class="bar-fill" style="width:${known ? job.progress : 38}%"></div></div>
       <div class="progress-line"><span>${job.status === "queued"
         ? "Waiting for a free slot…" : STAGE_LABELS[STAGE_KEYS.indexOf(job.stage)] + "…"}</span>
       <span>${known ? Math.round(job.progress) + "%" : ""}</span></div>
       <div class="job-actions">
         <button type="button" class="secondary small-btn" data-act="pause" data-id="${job.id}">Pause</button>
         <button type="button" class="secondary small-btn" data-act="cancel" data-id="${job.id}">Cancel</button>
       </div>`;
  } else if (job.status === "done") {
    body = `<p class="ready-line">Ready — Save to Files, then open it in VLC.</p>
      <div class="job-actions">
        <a class="primary" href="${esc(job.download_url)}">Save file to Files</a>
        <button type="button" class="secondary small-btn" data-act="play" data-id="${job.id}">▶ Play here</button>
        ${context === "library" || context === "music" ? `
        <button type="button" class="secondary small-btn" data-act="keep" data-id="${job.id}">${job.kept ? "Kept ✓" : "Keep"}</button>
        <button type="button" class="secondary small-btn" data-act="addPlaylist" data-id="${job.id}">+ Playlist</button>
        ${job.cover_url ? `<button type="button" class="secondary small-btn" data-act="cover" data-id="${job.id}">Cover art</button>` : ""}
        <button type="button" class="secondary small-btn" data-act="rename" data-id="${job.id}">Rename</button>
        <button type="button" class="secondary small-btn" data-act="delete" data-id="${job.id}">Delete</button>` : `
        <button type="button" class="secondary small-btn" data-act="keep" data-id="${job.id}">${job.kept ? "Kept ✓" : "Keep in Library"}</button>`}
      </div>`;
  } else {
    body = `<div class="error-box"><strong>${job.status === "cancelled" ? "Cancelled." : "That download didn’t work."}</strong>
        <span>${esc(shortError(job.error))}</span></div>
      <div class="job-actions">
        <button type="button" class="secondary small-btn" data-act="retry" data-id="${job.id}">Try again</button>
        <button type="button" class="secondary small-btn" data-act="edit" data-id="${job.id}">Edit link</button>
      </div>`;
  }
  const jobThumb = thumbSrc(job.cover_url || job.thumbnail);
  const icon = job.media_type === "audio" ? "♪" : "▶";
  const thumbImg = jobThumb
    ? `<span class="thumb-wrap"><img class="job-thumb" data-thumb-fallback="1" src="${esc(jobThumb)}" alt="" loading="lazy"><span class="job-icon" aria-hidden="true" hidden>${icon}</span></span>` : "";
  const thumb = job.cover_url && jobThumb
    ? `<button type="button" class="thumb-btn" data-act="cover" data-id="${job.id}" aria-label="View cover art">${thumbImg}</button>`
    : thumbImg || `<span class="job-icon" aria-hidden="true">${icon}</span>`;
  return `<li>${context === "queue" || job.status !== "done" ? "" : ""}
    <div class="job-head">${thumb}
      <div class="job-main">
        <div class="job-title" dir="auto">${esc(title)}</div>
        <div class="job-sub">${esc(meta)}</div>
      </div>
      <span class="status-chip ${job.status}">${chip}</span>
    </div>${body}</li>`;
}
function bindJobActions(root) {
  root.querySelectorAll("[data-act]").forEach((b) =>
    b.addEventListener("click", () => jobAction(b.dataset.act, b.dataset.id)));
}
async function jobAction(act, id) {
  const job = jobs.find((j) => j.id === id) || libraryItems.find((j) => j.id === id);
  try {
    if (act === "pause") {
      await api(`/api/jobs/${id}/pause`, { method: "POST", body: "{}" });
      toast("Paused — progress kept");
    } else if (act === "resume") {
      await api(`/api/jobs/${id}/resume`, { method: "POST", body: "{}" });
      toast("Resuming download");
      startPolling();
    } else if (act === "addPlaylist" && job) {
      await addToPlaylistFlow(job);
      return;
    } else if (act === "cancel") {
      await api(`/api/jobs/${id}/cancel`, { method: "POST", body: "{}" });
      toast("Download cancelled");
    } else if (act === "retry") {
      await api(`/api/jobs/${id}/retry`, { method: "POST", body: "{}" });
      toast("Trying again");
      switchTab("queue");
    } else if (act === "edit" && job) {
      $("url").value = job.url || "";
      switchTab("download"); syncUrlUi(); $("url").focus();
      return;
    } else if (act === "keep" && job) {
      await api(`/api/library/${id}/keep`, { method: "POST",
        body: JSON.stringify({ kept: !job.kept }) });
      toast(job.kept ? "Will auto-delete again" : "Kept — never auto-deletes");
      await refreshLibrary(); await refreshJobs(false);
      return;
    } else if (act === "rename" && job) {
      const name = prompt("New name", job.filename.replace(/\.[^.]+$/, ""));
      if (!name) return;
      await api(`/api/library/${id}/rename`, { method: "POST",
        body: JSON.stringify({ filename: name }) });
      toast("Renamed");
      await refreshLibrary();
      return;
    } else if (act === "delete" && job) {
      if (!confirm(`Delete “${job.filename}” from the server?`)) return;
      await api(`/api/library/${id}`, { method: "DELETE" });
      toast("Deleted");
      await refreshLibrary(); await refreshJobs(false);
      return;
    } else if (act === "cover" && job) {
      openCover(job);
      return;
    } else if (act === "play" && job) {
      openPlayer(job);
      return;
    }
    await refreshJobs(false);
  } catch (e) {
    if (e.status === 401) return sessionExpired();
    toast(e.message);
  }
}

/* ---------------- Polling ---------------- */
async function refreshJobs(render = true) {
  try {
    const data = await api("/api/jobs");
    const before = new Set(jobs.filter((j) => j.status === "done").map((j) => j.id));
    jobs = data.jobs;
    for (const j of jobs) {
      if (j.status === "done" && !before.has(j.id) && !toastedReady.has(j.id)) {
        toastedReady.add(j.id);
        setY("done", 2600);
        if (currentTab === "queue") confetti();
        if (currentTab !== "queue") toast("Ready: " + (j.title || j.filename));
        refreshLibrary();
      }
    }
    const active = jobs.filter((j) => j.status === "queued" || j.status === "running").length;
    const paused = jobs.filter((j) => j.status === "paused").length;
    if (active) setY("working");
    const hub = $("hubStatus");
    if (hub) hub.textContent = active
      ? `Ace is downloading ${active} file${active > 1 ? "s" : ""} for you. Derech is Yosef’s scenic motorcycle navigation.`
      : "Ace is ready. Derech is Yosef’s scenic motorcycle navigation (private beta).";
    const badge = $("queueBadge");
    badge.hidden = !(active + paused);
    badge.textContent = active + paused;
    $("queueBulk").hidden = !(active + paused);
    $("pauseAllBtn").disabled = !active;
    $("resumeAllBtn").disabled = !paused;
    if (render || currentTab === "queue") {
      const visible = jobs.filter((j) => j.status !== "done" ||
        Date.now() / 1000 - j.created_at < 3600);
      $("queueEmpty").hidden = visible.length > 0;
      $("clearFailedBtn").hidden = !visible.some((j) => j.status === "error" || j.status === "cancelled");
      $("queueList").innerHTML = visible.map((j) => jobCard(j, "queue")).join("");
      bindJobActions($("queueList"));
    }
    return active;
  } catch (e) {
    if (e.status === 401) { sessionExpired(); return 0; }
    return 1; // keep polling through a network blip
  }
}
function startPolling() {
  stopPolling();
  const tick = async () => {
    const active = await refreshJobs(false);
    pollTimer = setTimeout(tick, active ? 2000 : 15000);
  };
  tick();
}
function stopPolling() { clearTimeout(pollTimer); }
on("refreshQueue", "click", () => refreshJobs());
on("clearFailedBtn", "click", async () => {
  try {
    const r = await api("/api/jobs/clear-failed", { method: "POST", body: "{}" });
    toast(r.removed ? `Cleared ${r.removed} failed` : "Nothing to clear");
    await refreshJobs();
  } catch (e) { if (e.status === 401) return sessionExpired(); toast(e.message); }
});

/* ---------------- Library / Music ---------------- */
let libFilter = "all";
document.querySelectorAll("[data-lib-filter]").forEach((b) =>
  b.addEventListener("click", () => {
    libFilter = b.dataset.libFilter;
    setSeg("[data-lib-filter]", "libFilter", libFilter);
    refreshLibrary();
  }));
on("librarySearch", "input", () => refreshLibrary());
on("librarySort", "change", () => refreshLibrary());
async function refreshLibrary() {
  try {
    const q = encodeURIComponent($("librarySearch").value.trim());
    const data = await api(`/api/library?q=${q}&type=${libFilter}&sort=${$("librarySort").value}`);
    libraryItems = data.items;
    $("storageInfo").textContent = data.storage_bytes
      ? fmtBytes(data.storage_bytes) + " on server" : "";
    $("retentionNote").textContent =
      `Files auto-delete ${data.ttl_hours >= 24 ? "after " + Math.round(data.ttl_hours / 24) + " day(s)" : "after " + data.ttl_hours + " hours"} unless you tap Keep. Kept files stay until you delete them.`;
    $("libraryEmpty").hidden = libraryItems.length > 0;
    $("libraryList").innerHTML = libraryItems.map((j) => jobCard(j, "library")).join("");
    bindJobActions($("libraryList"));
    const music = libraryItems.filter((j) => j.media_type === "audio");
    // Music ignores the library filter/search: fetch all audio if filtered out.
    const musicItems = libFilter === "video" || q
      ? (await api("/api/library?type=audio&sort=newest")).items : music;
    $("musicEmpty").hidden = musicItems.length > 0;
    $("musicList").innerHTML = musicItems.map((j) => jobCard(j, "music")).join("");
    bindJobActions($("musicList"));
    playerQueue = musicItems;
  } catch (e) {
    if (e.status === 401) sessionExpired();
  }
}

/* ---------------- Player ---------------- */
let playerQueue = [];
let playerJob = null;
let shuffle = false, repeat = false;
function mediaEl() { return playerJob && playerJob.media_type === "audio" ? $("playerAudio") : $("playerVideo"); }
function openPlayer(job, queue) {
  playerJob = job;
  if (queue && queue.length) playerQueue = queue;
  else if (!playerQueue.some((j) => j.id === job.id)) playerQueue = [job];
  $("playerTitle").textContent = job.title || job.filename;
  $("playerDownload").href = job.download_url;
  const cover = $("playerCover");
  const coverSrc = thumbSrc(job.cover_url || job.thumbnail);
  if (coverSrc && job.media_type === "audio") {
    cover.src = coverSrc; cover.hidden = false;
  } else cover.hidden = true;
  const coverDl = $("playerCoverDownload");
  if (coverDl) coverDl.hidden = !job.cover_url;
  const video = $("playerVideo"), audio = $("playerAudio");
  const el = job.media_type === "audio" ? audio : video;
  const other = job.media_type === "audio" ? video : audio;
  other.hidden = true; other.pause(); other.removeAttribute("src");
  el.hidden = false;
  el.src = "/stream/" + job.id;
  el.playbackRate = Number($("speedSelect").value);
  const pos = store.get("pos." + job.id, 0);
  el.addEventListener("loadedmetadata", function seek() {
    if (pos > 5 && pos < el.duration - 10) el.currentTime = pos;
    el.removeEventListener("loadedmetadata", seek);
  });
  $("playerSheet").hidden = false;
  el.play().catch(() => {});
}
function closePlayer() {
  const el = mediaEl();
  if (el && playerJob) store.set("pos." + playerJob.id, el.currentTime || 0);
  if (el) el.pause();
  $("playerSheet").hidden = true;
}
on("playerClose", "click", closePlayer);
on("playerSheet", "click", (e) => { if (e.target === e.currentTarget) closePlayer(); });
function stepPlayer(dir) {
  if (!playerQueue.length || !playerJob) return;
  let i = playerQueue.findIndex((j) => j.id === playerJob.id);
  i = shuffle ? Math.floor(Math.random() * playerQueue.length)
              : (i + dir + playerQueue.length) % playerQueue.length;
  openPlayer(playerQueue[i]);
}
on("nextBtn", "click", () => stepPlayer(1));
on("prevBtn", "click", () => stepPlayer(-1));
on("shuffleBtn", "click", (e) => {
  shuffle = !shuffle; e.currentTarget.setAttribute("aria-pressed", String(shuffle));
  toast("Shuffle " + (shuffle ? "on" : "off"));
});
on("repeatBtn", "click", (e) => {
  repeat = !repeat; e.currentTarget.setAttribute("aria-pressed", String(repeat));
  toast("Repeat " + (repeat ? "on" : "off"));
});
on("speedSelect", "change", (e) => {
  const el = mediaEl(); if (el) el.playbackRate = Number(e.target.value);
});
[$("playerAudio"), $("playerVideo")].forEach((el) => {
  el.addEventListener("timeupdate", () => {
    if (playerJob && Math.floor(el.currentTime) % 5 === 0)
      store.set("pos." + playerJob.id, el.currentTime);
  });
  el.addEventListener("ended", () => {
    if (playerJob) store.del("pos." + playerJob.id);
    if (repeat) { el.currentTime = 0; el.play().catch(() => {}); }
    else if (playerQueue.length > 1) stepPlayer(1);
  });
});

/* ---------------- Settings ---------------- */
async function loadSettings() {
  try {
    settings = await api("/api/settings");
    $("setQuality").value = settings.default_quality;
    $("setConcurrent").value = String(settings.max_concurrent);
    $("setTtl").value = String(Math.round(settings.ttl_hours));
    $("setSubtitles").checked = !!settings.subtitles_default;
    $("setCoverArt").checked = settings.cover_art !== false;
    if (!store.get("qualityTouched", false)) setQuality(settings.default_quality);
    $("subtitlesToggle").checked = !!settings.subtitles_default;
    $("subtitleLangRow").hidden = !settings.subtitles_default;
  } catch (e) { if (e.status === 401) sessionExpired(); }
  $("setClipboard").checked = store.get("offerClipboard", true);
}
let settingsTimer = null;
function saveSettings() {
  clearTimeout(settingsTimer);
  settingsTimer = setTimeout(async () => {
    try {
      settings = await api("/api/settings", { method: "POST", body: JSON.stringify({
        default_quality: $("setQuality").value,
        max_concurrent: Number($("setConcurrent").value),
        ttl_hours: Number($("setTtl").value),
        subtitles_default: $("setSubtitles").checked,
        cover_art: $("setCoverArt").checked,
      }) });
      $("settingsSaved").textContent = "Saved ✓";
      setTimeout(() => { $("settingsSaved").textContent = ""; }, 2200);
    } catch (e) {
      if (e.status === 401) return sessionExpired();
      $("settingsSaved").textContent = e.message;
    }
  }, 350);
}
["setQuality", "setConcurrent", "setTtl", "setSubtitles", "setCoverArt"].forEach((id) =>
  $(id).addEventListener("change", saveSettings));
on("setClipboard", "change", (e) =>
  store.set("offerClipboard", e.target.checked));
document.querySelectorAll(".choice").forEach((b) =>
  b.addEventListener("click", () => store.set("qualityTouched", true)));

/* Guide / feedback / update / reset */
on("guideBtn", "click", () => { $("guideSheet").hidden = false; });
on("guideClose", "click", () => {
  $("guideSheet").hidden = true; store.set("guideSeen", true);
});
on("guideSheet", "click", (e) => {
  if (e.target === e.currentTarget) $("guideSheet").hidden = true;
});
on("crashLink", "click", () => {
  const body = encodeURIComponent(
    `What happened:\n\n\nAce Web version: ${$("versionInfo").textContent}\n` +
    `Device: ${navigator.userAgent}\nPage: ${location.href}`);
  location.href = `mailto:ace-reviews@muse.ai?subject=${encodeURIComponent("Ace Web problem report")}&body=${body}`;
});
on("updateBtn", "click", async () => {
  $("updateInfo").textContent = "Checking…";
  try {
    const me = await api("/api/me");
    if ($("versionInfo")) $("versionInfo").textContent = "Ace Web " + me.version;
    if ("serviceWorker" in navigator) {
      const reg = await navigator.serviceWorker.getRegistration();
      if (reg) await reg.update();
    }
    $("updateInfo").textContent = "You’re on the latest Ace Web (" + me.version + "). New versions load automatically when the server updates.";
  } catch (e) {
    $("updateInfo").textContent = e.message;
  }
});
on("resetBtn", "click", async () => {
  if (!confirm("Reset Ace on this iPhone? This clears recents, presets, and playback positions here. Server files and settings stay.")) return;
  Object.keys(localStorage).filter((k) => k.startsWith("ace."))
    .forEach((k) => localStorage.removeItem(k));
  if ("caches" in window) {
    const keys = await caches.keys();
    await Promise.all(keys.map((k) => caches.delete(k)));
  }
  toast("Ace reset on this iPhone");
  renderRecents(); renderPresets();
});

/* ---------------- Unified bar: link / playlist / search ---------------- */
let searchCategory = "top", sourceFilter = "all", searchArtists = [];
let currentPlaylist = null;

function renderSearch() {
  const list = $("searchResults");
  if (searchCategory === "artists") {
    list.innerHTML = searchArtists.map((a, i) => `
      <li><div class="search-result">
        ${a.thumbnail ? `<span class="thumb-wrap"><img class="search-thumb" data-thumb-fallback="1" src="${esc(thumbSrc(a.thumbnail))}" alt="" loading="lazy"><span class="job-icon" aria-hidden="true" hidden>♪</span></span>` : `<span class="job-icon" aria-hidden="true">♪</span>`}
        <div class="search-main">
          <div class="search-title" dir="auto">${esc(a.name)}</div>
          <div class="type-label">Artist · ${esc(a.site)}</div>
          <div class="job-actions"><button type="button" class="secondary small-btn" data-artist="${i}">Top tracks</button></div>
        </div></div></li>`).join("");
    list.querySelectorAll("[data-artist]").forEach((b) =>
      b.addEventListener("click", () => {
        $("url").value = searchArtists[Number(b.dataset.artist)].name;
        searchCategory = "songs"; syncChips(); syncUrlUi(); runSearch();
      }));
    return;
  }
  const rows = searchResults.filter((r) =>
    sourceFilter === "all" || r.site === sourceFilter);
  const type = searchCategory === "playlists" ? "Playlist"
    : searchCategory === "albums" ? "Album" : "Song";
  list.innerHTML = rows.map((r) => {
    const i = searchResults.indexOf(r);
    return `<li><div class="search-result">
      ${r.thumbnail ? `<span class="thumb-wrap"><img class="search-thumb" data-thumb-fallback="1" src="${esc(thumbSrc(r.thumbnail))}" alt="" loading="lazy"><span class="job-icon" aria-hidden="true" hidden>♪</span></span>` : `<span class="job-icon" aria-hidden="true">♪</span>`}
      <div class="search-main">
        <div class="search-title" dir="auto">${esc(r.title)}</div>
        <div class="type-label">${type}${r.uploader ? " · " + esc(r.uploader) : ""}${r.duration ? " · " + fmtDuration(r.duration) : ""} <span class="src-badge">${esc(r.site)}</span></div>
        <div class="job-actions">
          <button type="button" class="secondary small-btn" data-search-download="${i}">Download</button>
          <button type="button" class="secondary small-btn" data-search-check="${i}">Check</button>
        </div>
      </div></div></li>`;
  }).join("");
  list.querySelectorAll("[data-search-check]").forEach((b) =>
    b.addEventListener("click", () => {
      const r = searchResults[Number(b.dataset.searchCheck)];
      $("url").value = r.url; syncUrlUi(); analyze();
      window.scrollTo({ top: 0, behavior: "smooth" });
    }));
  list.querySelectorAll("[data-search-download]").forEach((b) =>
    b.addEventListener("click", async () => {
      const r = searchResults[Number(b.dataset.searchDownload)];
      b.disabled = true; b.textContent = "Queueing…";
      try {
        await api("/api/jobs", { method: "POST", body: JSON.stringify({
          url: r.url, quality, audio_format: audioFormat,
          subtitles: $("subtitlesToggle").checked, subtitle_langs: subLang,
          title: r.title, thumbnail: r.thumbnail, duration: r.duration,
          uploader: r.uploader }) });
        pushRecent(r.url); setY("working");
        toast("Download started: " + r.title);
        switchTab("queue"); startPolling();
      } catch (e) {
        if (e.status === 401) return sessionExpired();
        $("searchError").textContent = e.message;
        b.disabled = false; b.textContent = "Download";
      }
    }));
}
function syncChips() {
  document.querySelectorAll("[data-category]").forEach((b) =>
    b.setAttribute("aria-checked", String(b.dataset.category === searchCategory)));
  document.querySelectorAll("[data-source-filter]").forEach((b) =>
    b.setAttribute("aria-checked", String(b.dataset.sourceFilter === sourceFilter)));
}
document.querySelectorAll("[data-category]").forEach((b) =>
  b.addEventListener("click", () => {
    searchCategory = b.dataset.category; syncChips();
    if (searchCategory === "playlists" || searchCategory === "albums") runSearch();
    else renderSearch();
  }));
document.querySelectorAll("[data-source-filter]").forEach((b) =>
  b.addEventListener("click", () => {
    sourceFilter = b.dataset.sourceFilter; syncChips(); renderSearch();
  }));

async function runSearch() {
  const query = $("url").value.trim();
  $("searchError").textContent = "";
  if (query.length < 2) { $("urlError").textContent = "Type a song, artist, or paste a link first."; return; }
  $("searchCard").hidden = false;
  $("searchStatus").textContent = "Searching YouTube + SoundCloud…";
  const btn = $("go"); btn.disabled = true; btn.textContent = "Searching…";
  try {
    const data = await api("/api/search", { method: "POST",
      body: JSON.stringify({ query, source: "all", category: searchCategory }) });
    searchResults = data.results || [];
    searchArtists = data.artists || [];
    const errs = Object.keys(data.errors || {});
    $("searchStatus").textContent = searchResults.length
      ? `${searchResults.length} results${errs.length ? " (" + errs.join(", ") + " didn’t answer)" : ""} — tap Download, or Check for formats.`
      : "No results. Try different words, or paste a link.";
    renderSearch();
    $("searchCard").scrollIntoView({ behavior: "smooth", block: "start" });
  } catch (e) {
    if (e.status === 401) return sessionExpired();
    $("searchError").textContent = e.message;
  } finally { btn.disabled = false; syncGoLabel(); }
}

async function loadPlaylist(url) {
  $("playlistCard").hidden = false;
  $("playlistName").textContent = "Loading playlist…";
  $("playlistStatus").textContent = "Reading tracks and matching them to YouTube / SoundCloud. This can take a bit.";
  $("playlistTracks").innerHTML = "";
  const btn = $("go"); btn.disabled = true; btn.textContent = "Loading playlist…";
  try {
    const data = await api("/api/playlist", { method: "POST",
      body: JSON.stringify({ url }) });
    currentPlaylist = data;
    const matched = data.tracks.filter((t) => t.matched).length;
    $("playlistName").textContent = data.name;
    $("playlistStatus").textContent =
      `${matched} of ${data.tracks.length} tracks matched to a downloadable source. Unmatched tracks are shown honestly — no fake downloads.`;
    $("playlistDownloadAll").disabled = !matched;
    $("playlistTracks").innerHTML = data.tracks.map((t, i) => `
      <li><div class="search-main">
        <div class="search-title" dir="auto">${esc(t.title)}</div>
        <div class="type-label">${esc(t.artist || "")}${t.duration ? " · " + fmtDuration(t.duration) : ""} ·
          ${t.matched ? `Matched ${esc(t.match.site)} · ${Math.round(t.confidence * 100)}%` : "No match found"}</div>
        ${t.matched ? `<div class="job-actions"><button type="button" class="secondary small-btn" data-pl-track="${i}">Download</button></div>` : ""}
      </div></li>`).join("");
    $("playlistTracks").querySelectorAll("[data-pl-track]").forEach((b) =>
      b.addEventListener("click", async () => {
        const t = currentPlaylist.tracks[Number(b.dataset.plTrack)];
        b.disabled = true; b.textContent = "Queueing…";
        try {
          await api("/api/jobs", { method: "POST", body: JSON.stringify({
            url: t.match.url, quality: "audio", audio_format: audioFormat,
            title: t.title, thumbnail: t.match.thumbnail || "",
            duration: t.duration, uploader: t.artist }) });
          toast("Download started: " + t.title); startPolling();
        } catch (e) {
          if (e.status === 401) return sessionExpired();
          toast(e.message); b.disabled = false; b.textContent = "Download";
        }
      }));
    $("playlistCard").scrollIntoView({ behavior: "smooth", block: "start" });
  } catch (e) {
    if (e.status === 401) return sessionExpired();
    $("playlistName").textContent = "Playlist";
    $("playlistStatus").textContent = e.message;
  } finally { btn.disabled = false; syncGoLabel(); }
}
on("playlistDownloadAll", "click", async () => {
  if (!currentPlaylist) return;
  const tracks = currentPlaylist.tracks.filter((t) => t.matched).map((t) => ({
    url: t.match.url, title: t.title, artist: t.artist,
    duration: t.duration, thumbnail: t.match.thumbnail || "" }));
  const btn = $("playlistDownloadAll");
  btn.disabled = true; btn.textContent = "Queueing…";
  try {
    const r = await api("/api/playlist/download", { method: "POST",
      body: JSON.stringify({ name: currentPlaylist.name, tracks,
        quality: "audio", audio_format: audioFormat }) });
    toast(`${r.queued} tracks queued into “${r.playlist}”`);
    switchTab("queue"); startPolling();
  } catch (e) {
    if (e.status === 401) return sessionExpired();
    toast(e.message);
  } finally { btn.disabled = false; btn.textContent = "Download all matched"; }
});

/* ---------------- Queue bulk pause/resume ---------------- */
on("pauseAllBtn", "click", async () => {
  try {
    const data = await api("/api/jobs/pause-all", { method: "POST", body: "{}" });
    toast(data.changed ? `Paused ${data.changed} download${data.changed > 1 ? "s" : ""}` : "Nothing to pause");
    await refreshJobs();
  } catch (e) { if (e.status === 401) sessionExpired(); else toast(e.message); }
});
on("resumeAllBtn", "click", async () => {
  try {
    const data = await api("/api/jobs/resume-all", { method: "POST", body: "{}" });
    toast(data.changed ? `Resumed ${data.changed} download${data.changed > 1 ? "s" : ""}` : "Nothing paused");
    await refreshJobs();
    startPolling();
  } catch (e) { if (e.status === 401) sessionExpired(); else toast(e.message); }
});

/* ---------------- Playlists ---------------- */
async function refreshPlaylists() {
  try {
    const data = await api("/api/playlists");
    playlists = data.playlists || [];
    renderPlaylists();
  } catch (e) {
    if (e.status === 401) sessionExpired();
  }
}
function renderPlaylists() {
  $("playlistsEmpty").hidden = playlists.length > 0;
  $("playlistList").innerHTML = playlists.map((p) => `
    <li>
      <div class="playlist-head">
        <div>
          <span class="playlist-name">${esc(p.name)}</span>
          <span class="muted small"> · ${p.count} file${p.count === 1 ? "" : "s"}</span>
        </div>
        <span class="status-chip ready">Kept</span>
      </div>
      <div class="job-actions">
        <button type="button" class="secondary small-btn" data-pl-play="${p.id}" ${p.count ? "" : "disabled"}>▶ Play all</button>
        <button type="button" class="secondary small-btn" data-pl-rename="${p.id}">Rename</button>
        <button type="button" class="secondary small-btn" data-pl-delete="${p.id}">Delete playlist</button>
      </div>
      ${p.count ? `<ol class="playlist-items">${p.items.map((item, i) => `
        <li>
          ${item.cover_url || item.thumbnail
            ? `<span class="thumb-wrap"><img class="job-thumb" data-thumb-fallback="1" src="${esc(thumbSrc(item.cover_url || item.thumbnail))}" alt="" loading="lazy"><span class="job-icon" aria-hidden="true" hidden>${item.media_type === "audio" ? "♪" : "▶"}</span></span>`
            : `<span class="job-icon" aria-hidden="true">${item.media_type === "audio" ? "♪" : "▶"}</span>`}
          <div class="playlist-item-main">
            <div class="job-title" dir="auto">${esc(item.title || item.filename)}</div>
            <div class="job-sub">${esc([item.uploader, item.duration ? fmtDuration(item.duration) : "", item.size_bytes ? fmtBytes(item.size_bytes) : ""].filter(Boolean).join(" · "))}</div>
          </div>
          <button type="button" class="mini-btn" data-pl-item-play="${p.id}:${item.id}" aria-label="Play ${esc(item.title || item.filename)}">▶</button>
          <button type="button" class="mini-btn" data-pl-up="${p.id}:${item.id}" aria-label="Move up" ${i === 0 ? "disabled" : ""}>↑</button>
          <button type="button" class="mini-btn" data-pl-down="${p.id}:${item.id}" aria-label="Move down" ${i === p.items.length - 1 ? "disabled" : ""}>↓</button>
          <button type="button" class="mini-btn" data-pl-remove="${p.id}:${item.id}" aria-label="Remove from playlist">✕</button>
        </li>`).join("")}</ol>`
      : `<p class="muted small">Empty — use “+ Playlist” on a library file to add it here.</p>`}
    </li>`).join("");
  const bind = (selector, fn) => document.querySelectorAll(selector)
    .forEach((b) => b.addEventListener("click", () => fn(b)));
  bind("[data-pl-play]", (b) => {
    const p = playlists.find((x) => x.id === b.dataset.plPlay);
    if (p && p.items.length) openPlayer(p.items[0], p.items);
  });
  bind("[data-pl-item-play]", (b) => {
    const [pid, jobId] = b.dataset.plItemPlay.split(":");
    const p = playlists.find((x) => x.id === pid);
    const item = p && p.items.find((x) => x.id === jobId);
    if (item) openPlayer(item, p.items);
  });
  bind("[data-pl-rename]", async (b) => {
    const p = playlists.find((x) => x.id === b.dataset.plRename);
    const name = prompt("Playlist name", p ? p.name : "");
    if (!name) return;
    await playlistApi(`/api/playlists/${b.dataset.plRename}/rename`, { name });
  });
  bind("[data-pl-delete]", async (b) => {
    const p = playlists.find((x) => x.id === b.dataset.plDelete);
    if (!confirm(`Delete playlist “${p ? p.name : ""}”? Files stay in Library.`)) return;
    try {
      await api(`/api/playlists/${b.dataset.plDelete}`, { method: "DELETE" });
      toast("Playlist deleted");
      await refreshPlaylists();
    } catch (e) { if (e.status === 401) sessionExpired(); else toast(e.message); }
  });
  const move = async (b, direction) => {
    const [pid, jobId] = b.split(":");
    await playlistApi(`/api/playlists/${pid}/move`,
                      { job_id: jobId, direction });
  };
  bind("[data-pl-up]", (b) => move(b.dataset.plUp, "up"));
  bind("[data-pl-down]", (b) => move(b.dataset.plDown, "down"));
  bind("[data-pl-remove]", async (b) => {
    const [pid, jobId] = b.dataset.plRemove.split(":");
    await playlistApi(`/api/playlists/${pid}/remove`, { job_id: jobId });
    toast("Removed from playlist");
  });
}
async function playlistApi(path, body) {
  try {
    const data = await api(path, { method: "POST", body: JSON.stringify(body) });
    playlists = data.playlists || playlists;
    renderPlaylists();
    return true;
  } catch (e) {
    if (e.status === 401) sessionExpired();
    else $("playlistError").textContent = e.message;
    return false;
  }
}
on("createPlaylistBtn", "click", async () => {
  $("playlistError").textContent = "";
  const name = $("newPlaylistName").value.trim();
  if (!name) { $("playlistError").textContent = "Give the playlist a name first."; return; }
  if (await playlistApi("/api/playlists", { name })) {
    $("newPlaylistName").value = "";
    toast(`Playlist “${name}” created`);
  }
});
on("newPlaylistName", "keydown", (e) => {
  if (e.key === "Enter") $("createPlaylistBtn").click();
});
async function addToPlaylistFlow(job) {
  if (!playlists.length) await refreshPlaylists();
  let playlist = null;
  if (playlists.length) {
    const list = playlists.map((p, i) => `${i + 1}. ${p.name} (${p.count})`).join("\n");
    const choice = prompt(
      `Add “${job.title || job.filename}” to which playlist?\n${list}\n\nType a number, or a new playlist name:`, "1");
    if (!choice) return;
    const idx = Number(choice) - 1;
    if (Number.isInteger(idx) && playlists[idx]) playlist = playlists[idx];
    else {
      const ok = await playlistApi("/api/playlists",
                                   { name: choice.trim(), job_id: job.id });
      if (ok) toast(`Added to “${choice.trim()}”`);
      return;
    }
  } else {
    const name = prompt("New playlist name", "My playlist");
    if (!name) return;
    const ok = await playlistApi("/api/playlists",
                                 { name: name.trim(), job_id: job.id });
    if (ok) toast(`Added to “${name.trim()}”`);
    return;
  }
  if (await playlistApi(`/api/playlists/${playlist.id}/add`,
                        { job_id: job.id })) {
    toast(`Added to “${playlist.name}”`);
  }
}


/* ---------------- Cover art lightbox (never navigates away) ---------------- */
let coverJob = null;
function openCover(job) {
  if (!job || !job.cover_url || !$("coverSheet")) return;
  coverJob = job;
  $("coverTitle").textContent = job.title || job.filename || "Cover art";
  $("coverImage").src = job.cover_url;  // inline view, no ?download=1
  const save = $("coverSave");
  save.href = job.cover_url + "?download=1";  // explicit Save only
  $("coverSheet").hidden = false;
  if ($("coverClose")) $("coverClose").focus();
}
function closeCover() { if ($("coverSheet")) $("coverSheet").hidden = true; }
on("coverClose", "click", closeCover);
on("coverDone", "click", closeCover);
on("coverSheet", "click", (e) => { if (e.target === e.currentTarget) closeCover(); });
on("playerCoverDownload", "click", () => { if (playerJob) openCover(playerJob); });
on("playerCover", "click", () => { if (playerJob) openCover(playerJob); });
on("coverShare", "click", async () => {
  const url = coverJob ? location.origin + coverJob.cover_url : location.href;
  const title = coverJob ? (coverJob.title || "Ace cover art") : "Ace";
  try {
    if (navigator.share) await navigator.share({ title, url });
    else if (navigator.clipboard) { await navigator.clipboard.writeText(url); toast("Cover link copied"); }
    else toast("Share is not available here — use Save cover");
  } catch { /* user cancelled share sheet */ }
});
document.addEventListener("keydown", (e) => {
  if (e.key === "Escape") { closeCover(); }
});

/* ---------------- PWA lifecycle / standalone / updates ---------------- */
const isStandalone = () =>
  matchMedia("(display-mode: standalone)").matches || navigator.standalone === true;
function syncInstallHint() {
  const hint = $("installHint");
  if (hint) hint.textContent = isStandalone()
    ? "Ace is installed on your Home Screen and opens full-screen."
    : "Add to Home Screen: in Safari tap Share → Add to Home Screen. Ace then opens full-screen like an app.";
}
window.addEventListener("online", () => {
  toast("Back online");
  if ($("appView") && !$("appView").hidden) refreshJobs(false);
});
window.addEventListener("offline", () =>
  toast("Offline — downloads keep running on your server"));
window.addEventListener("pageshow", () => {
  syncInstallHint();
  if ($("appView") && !$("appView").hidden) refreshJobs(false);
});
on("updateReloadBtn", "click", () => location.reload());
async function registerServiceWorker() {
  if (!("serviceWorker" in navigator)) return;
  try {
    const reg = await navigator.serviceWorker.register("/sw.js");
    const notify = () => { if ($("updateNotice")) $("updateNotice").hidden = false; };
    if (reg.waiting && navigator.serviceWorker.controller) notify();
    reg.addEventListener("updatefound", () => {
      const worker = reg.installing;
      if (!worker) return;
      worker.addEventListener("statechange", () => {
        if (worker.state === "installed" && navigator.serviceWorker.controller) notify();
      });
    });
  } catch { /* shell still works online without SW */ }
}

/* ---------------- Boot ---------------- */
async function enterApp() {
  showApp();
  await loadSettings();
  renderRecents();
  renderPresets();
  await refreshJobs();
  await refreshLibrary();
  await refreshPlaylists();
  startPolling();
  if (!store.get("guideSeen", false)) $("guideSheet").hidden = false;
  offerClipboard();
}
async function boot() {
  try { bootSetup(); } catch (e) { console.warn("boot setup", e); }
  await bootAuth();
}
function bootSetup() {
  document.body.dataset.mode = mode;
  setQuality(quality);
  applyMode(mode);
  setSeg("[data-audio-format]", "audioFormat", audioFormat);
  setSeg("[data-sub-lang]", "subLang", subLang);
  // Shortcut flow: https://HOST/?url=<encoded shared link or text>
  sharedParam = new URLSearchParams(location.search).get("url");
  const shared = sharedParam;
  if (shared) {
    const urls = extractUrls(shared);
    $("url").value = urls.length ? urls.join("\n") : shared;
    history.replaceState(null, "", location.pathname);
  }
  syncUrlUi();
}
let sharedParam = null;
async function bootAuth() {
  const shared = sharedParam;
  registerServiceWorker(); syncInstallHint();
  try {
    const me = await api("/api/me");
    if ($("versionInfo")) $("versionInfo").textContent = "Ace Web " + me.version;
    if (me.authed) {
      await enterApp();
      if (shared && extractUrls($("url").value).length === 1) analyze();
    } else {
      showLogin();
      if (shared) $("loginIntro").textContent =
        "Link received. Unlock Ace and it will be ready to download.";
    }
  } catch {
    showLogin("Couldn’t reach your Ace server. Check Tailscale / Wi-Fi, then unlock.");
  }
}
document.addEventListener("visibilitychange", () => {
  if (document.hidden) { stopPolling(); return; }
  if ($("appView") && !$("appView").hidden) {
    refreshJobs(false); offerClipboard(); startPolling();
  }
});
boot();
