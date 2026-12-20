"use strict";
const $ = (id) => document.getElementById(id);
let quality = "best";
let pollTimer = null;

// Shortcut flow: https://HOST/?url=<encoded shared link>
const shared = new URLSearchParams(location.search).get("url");
if (shared) $("url").value = shared;

document.querySelectorAll(".choice").forEach((btn) => {
  btn.addEventListener("click", () => {
    quality = btn.dataset.quality;
    document.querySelectorAll(".choice").forEach((b) => {
      b.classList.toggle("selected", b === btn);
      b.setAttribute("aria-checked", b === btn ? "true" : "false");
    });
  });
});

async function api(path, options) {
  const res = await fetch(path, {
    headers: { "Content-Type": "application/json" },
    credentials: "same-origin",
    ...options,
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.error || ("Error " + res.status));
  return data;
}

async function refreshAuth() {
  const me = await api("/api/me").catch(() => ({ authed: false }));
  $("login").hidden = me.authed;
  $("app").hidden = !me.authed;
}

$("loginBtn").addEventListener("click", async () => {
  $("loginError").textContent = "";
  try {
    await api("/api/login", {
      method: "POST",
      body: JSON.stringify({ token: $("token").value.trim() }),
    });
    $("token").value = "";
    await refreshAuth();
  } catch (e) { $("loginError").textContent = e.message; }
});

function setStatus(text, pct) {
  $("status").hidden = false;
  $("statusText").textContent = text;
  $("barFill").style.width = Math.max(0, Math.min(100, pct || 0)) + "%";
}

async function poll(jobId) {
  try {
    const job = await api("/api/jobs/" + jobId);
    if (job.status === "done") {
      setStatus("Ready: " + job.filename, 100);
      const btn = $("downloadBtn");
      btn.href = job.download_url;
      btn.hidden = false;
      $("retry").hidden = true;
      $("go").disabled = false;
      return;
    }
    if (job.status === "error") {
      setStatus(job.error || "Download failed.", 0);
      $("retry").hidden = false;
      $("go").disabled = false;
      return;
    }
    setStatus(job.status === "queued" ? "Waiting…" :
      "Downloading… " + Math.round(job.progress) + "%", job.progress);
    pollTimer = setTimeout(() => poll(jobId), 1200);
  } catch (e) {
    setStatus(e.message, 0);
    $("retry").hidden = false;
    $("go").disabled = false;
  }
}

async function start() {
  $("error").textContent = "";
  $("downloadBtn").hidden = true;
  $("retry").hidden = true;
  clearTimeout(pollTimer);
  const url = $("url").value.trim();
  if (!url) { $("error").textContent = "Paste a link first."; return; }
  $("go").disabled = true;
  setStatus("Starting…", 2);
  try {
    const job = await api("/api/jobs", {
      method: "POST", body: JSON.stringify({ url, quality }),
    });
    poll(job.id);
  } catch (e) {
    setStatus(e.message, 0);
    $("retry").hidden = false;
    $("go").disabled = false;
  }
}
$("go").addEventListener("click", start);
$("retry").addEventListener("click", start);

if ("serviceWorker" in navigator) navigator.serviceWorker.register("/sw.js");
refreshAuth();
