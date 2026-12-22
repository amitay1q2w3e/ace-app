/* Fail-safe: if app.js dies (stale cached shell mix), never show blank.
   Loaded before app.js; checks both views are still hidden after 5s. */
(function () {
  function stuck() {
    var login = document.getElementById("loginView");
    var app = document.getElementById("appView");
    return (!login || login.hidden) && (!app || app.hidden);
  }
  function showReload() {
    if (!stuck() || document.getElementById("bootGuard")) return;
    var box = document.createElement("div");
    box.id = "bootGuard";
    box.setAttribute("role", "alert");
    box.style.cssText = "margin:16px;padding:20px;border-radius:16px;" +
      "background:#141d38;color:#fff;font:16px -apple-system,sans-serif;text-align:center";
    box.innerHTML = "<p><strong>Ace needs a fresh copy.</strong></p>" +
      "<p>Tap below to reload the latest version.</p>";
    var btn = document.createElement("button");
    btn.textContent = "Reload Ace";
    btn.style.cssText = "min-height:48px;padding:12px 24px;border:0;border-radius:12px;" +
      "background:#ff6b4a;color:#fff;font-size:17px;font-weight:700";
    btn.onclick = function () {
      var done = function () { location.reload(); };
      var jobs = [];
      if ("caches" in window) jobs.push(caches.keys().then(function (ks) {
        return Promise.all(ks.map(function (k) { return caches.delete(k); }));
      }));
      if ("serviceWorker" in navigator) jobs.push(
        navigator.serviceWorker.getRegistrations().then(function (rs) {
          return Promise.all(rs.map(function (r) { return r.unregister(); }));
        }));
      Promise.all(jobs).then(done, done);
    };
    box.appendChild(btn);
    var shell = document.getElementById("shell") || document.body;
    shell.appendChild(box);
  }
  window.addEventListener("error", function () { setTimeout(showReload, 300); });
  setTimeout(showReload, 5000);
})();
