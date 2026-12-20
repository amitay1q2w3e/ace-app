#!/usr/bin/env bash
# Ace Web post-credentials configuration (run on the VM, over SSH).
#
# Prereqs: repo cloned, Docker installed (cloud-init or
# install-oracle.sh), and TAILSCALE_AUTH_KEY available via the
# environment or web-private/.env (chmod 600). See SETUP_CHECKLIST.md
# and SECRETS.md. Secrets are never printed or committed.
#
# Does, idempotently:
#   1. Refuses to run while required PLACEHOLDER values remain.
#   2. Ensures .env + ACE_TOKEN exist (via install-oracle.sh, quiet).
#   3. Joins the tailnet if needed (auth key via temp file, deleted).
#   4. tailscale serve HTTPS -> 127.0.0.1:8765 (tailnet only).
#   5. docker compose up, health + login + validation smoke checks.
#   6. Records ACE_HOSTNAME in .env, prints iPhone URL + Shortcut steps.
set -euo pipefail

cd "$(dirname "$0")/.."
APP_DIR="$(pwd)"

if [[ ! -f docker-compose.yml || ! -f server.py ]]; then
  echo "ERROR: run this from the web-private/ directory." >&2
  exit 1
fi

# --- Load .env (secrets stay in this process only) ----------------------
if [[ -f .env ]]; then
  chmod 600 .env
  set -a
  # shellcheck disable=SC1091
  . ./.env
  set +a
fi

# --- Refuse placeholders -------------------------------------------------
fail_placeholder() {
  echo "ERROR: $1 is still a placeholder. Fill it per deploy/SETUP_CHECKLIST.md" >&2
  echo "       (secrets go in $APP_DIR/.env chmod 600 or the environment — never git/chat)." >&2
  exit 1
}

case "${ACE_TOKEN:-}" in
  PLACEHOLDER*|change-me*) fail_placeholder "ACE_TOKEN" ;;
esac
case "${TAILSCALE_AUTH_KEY:-}" in
  PLACEHOLDER*) fail_placeholder "TAILSCALE_AUTH_KEY" ;;
esac

# --- App installed + running ---------------------------------------------
if [[ ! -f .env ]] || ! grep -q '^ACE_TOKEN=.\+' .env; then
  echo "==> No .env/ACE_TOKEN yet; running installer (token not printed)..."
  ACE_TOKEN_QUIET=1 bash deploy/install-oracle.sh
  set -a
  # shellcheck disable=SC1091
  . ./.env
  set +a
fi
case "${ACE_TOKEN:-}" in
  ""|PLACEHOLDER*|change-me*) fail_placeholder "ACE_TOKEN" ;;
esac

if docker info >/dev/null 2>&1; then DOCKER=(docker); else DOCKER=(sudo docker); fi
echo "==> Starting Ace Web..."
"${DOCKER[@]}" compose up -d --build

# --- Tailscale ------------------------------------------------------------
if ! command -v tailscale >/dev/null 2>&1; then
  echo "==> Installing Tailscale..."
  curl -fsSL https://tailscale.com/install.sh | sh
fi

if sudo tailscale status >/dev/null 2>&1; then
  echo "==> Tailscale already up; skipping auth-key join."
else
  if [[ -z "${TAILSCALE_AUTH_KEY:-}" ]]; then
    echo "ERROR: Tailscale is not up and TAILSCALE_AUTH_KEY is not set." >&2
    echo "Put it in $APP_DIR/.env (chmod 600) or the environment. See deploy/SECRETS.md." >&2
    exit 1
  fi
  echo "==> Joining tailnet (auth key via temp file, deleted after)..."
  KEY_FILE="$(mktemp)"
  chmod 600 "$KEY_FILE"
  trap 'rm -f "$KEY_FILE"' EXIT
  printf '%s' "$TAILSCALE_AUTH_KEY" > "$KEY_FILE"
  sudo tailscale up --auth-key="file:$KEY_FILE" --hostname=ace-web
  rm -f "$KEY_FILE"
  trap - EXIT
  unset TAILSCALE_AUTH_KEY
fi

echo "==> Serving Ace to the tailnet only (HTTPS, never Funnel)..."
sudo tailscale serve --bg 8765 >/dev/null
sudo tailscale serve status || true

HOSTNAME_TS="$(sudo tailscale status --json 2>/dev/null \
  | python3 -c 'import json,sys; print(json.load(sys.stdin)["Self"]["DNSName"].rstrip("."))' 2>/dev/null || true)"
if [[ -z "$HOSTNAME_TS" ]]; then
  HOSTNAME_TS="${ACE_HOSTNAME:-}"
fi
case "$HOSTNAME_TS" in
  ""|PLACEHOLDER*)
    echo "ERROR: could not determine tailnet hostname. Check 'tailscale status' and MagicDNS/HTTPS in the admin console." >&2
    exit 1
    ;;
esac

# Record hostname (not secret) in .env, preserving chmod 600.
if grep -q '^ACE_HOSTNAME=' .env; then
  sed -i "s|^ACE_HOSTNAME=.*|ACE_HOSTNAME=$HOSTNAME_TS|" .env
else
  echo "ACE_HOSTNAME=$HOSTNAME_TS" >> .env
fi
chmod 600 .env

# --- Smoke checks (no copyrighted media, no token printed) ---------------
echo "==> Smoke checks..."
for _ in $(seq 1 30); do
  curl -fsS http://127.0.0.1:8765/healthz >/dev/null 2>&1 && break
  sleep 2
done
curl -fsS http://127.0.0.1:8765/healthz >/dev/null
echo "    healthz OK"

CODE="$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:8765/api/me)"
[[ "$CODE" == "401" ]] || { echo "ERROR: unauthenticated /api/me returned $CODE, expected 401." >&2; exit 1; }
echo "    unauthenticated request rejected (401) OK"

# Session cookie is Secure (HTTPS via Tailscale Serve in real use), so
# curl will not replay it over plain localhost HTTP from a cookie jar.
# Extract it from the login response headers and send it explicitly;
# it is never printed.
HEADERS="$(mktemp)"; chmod 600 "$HEADERS"; trap 'rm -f "$HEADERS"' EXIT
curl -fsS -D "$HEADERS" -o /dev/null -H 'Content-Type: application/json' \
  -d "{\"token\":\"$ACE_TOKEN\"}" http://127.0.0.1:8765/api/login
SESSION="$(grep -i '^set-cookie:' "$HEADERS" | head -1 | sed -E 's/^[Ss]et-[Cc]ookie:[[:space:]]*([^;]+).*/\1/' | tr -d '\r')"
rm -f "$HEADERS"; trap - EXIT
[[ -n "$SESSION" ]] || { echo "ERROR: login did not return a session cookie." >&2; exit 1; }
curl -fsS -H "Cookie: $SESSION" http://127.0.0.1:8765/api/me >/dev/null
echo "    login + session OK"

CODE="$(curl -s -H "Cookie: $SESSION" -o /dev/null -w '%{http_code}' \
  -H 'Content-Type: application/json' \
  -d '{"url":"not-a-url","quality":"best"}' http://127.0.0.1:8765/api/jobs)"
[[ "$CODE" == "400" ]] || { echo "ERROR: invalid-URL submit returned $CODE, expected 400." >&2; exit 1; }
echo "    invalid URL rejected (400) OK"
unset SESSION
unset ACE_TOKEN

cat <<EOF

==================================================================
Ace Web is configured and private (tailnet-only).

iPhone URL:  https://$HOSTNAME_TS/

Next on the iPhone (Tailscale app installed, signed in, ON):
  1. Open the URL in Safari, log in with ACE_TOKEN
     (retrieve it from the server .env / Secure Vault — never chat).
  2. Share -> Add to Home Screen -> name it Ace.
  3. Create the "Save with Ace" Shortcut per deploy/ios-shortcut.md
     using hostname: $HOSTNAME_TS
  4. Share a link -> Save with Ace -> pick quality ->
     Save file to Files -> open in VLC.
  5. Prove privacy: turn Tailscale OFF, URL must stop loading.

Housekeeping: expire/delete the Tailscale auth key in the admin
console now that the VM has joined. Full checklist:
deploy/SETUP_CHECKLIST.md
==================================================================
EOF
