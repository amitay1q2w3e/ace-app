#!/usr/bin/env bash
# Ace Web installer for any Ubuntu VM (AWS EC2, Oracle, or a VPS;
# ARM64 or x86_64 — the Docker apt repo arch is auto-detected).
#
# Run from the web-private/ directory:
#   bash deploy/install-vm.sh
#
# Idempotent: safe to re-run. Installs Docker + Compose plugin if
# missing, creates .env with a generated ACE_TOKEN only if .env does
# not already exist (never overwrites it), starts the app bound to
# 127.0.0.1:8765, and health-checks it. The token is printed exactly
# once, when first generated, to this terminal only.
set -euo pipefail

cd "$(dirname "$0")/.."
APP_DIR="$(pwd)"

if [[ ! -f docker-compose.yml || ! -f server.py ]]; then
  echo "ERROR: run this from the web-private/ directory (docker-compose.yml not found in $APP_DIR)." >&2
  exit 1
fi

# --- Docker + Compose plugin -------------------------------------------
if ! command -v docker >/dev/null 2>&1; then
  echo "==> Installing Docker (official apt repository)..."
  sudo apt-get update
  sudo apt-get install -y --no-install-recommends ca-certificates curl gnupg
  sudo install -m 0755 -d /etc/apt/keyrings
  if [[ ! -f /etc/apt/keyrings/docker.gpg ]]; then
    curl -fsSL https://download.docker.com/linux/ubuntu/gpg \
      | sudo gpg --dearmor -o /etc/apt/keyrings/docker.gpg
    sudo chmod a+r /etc/apt/keyrings/docker.gpg
  fi
  # shellcheck disable=SC1091
  . /etc/os-release
  echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.gpg] https://download.docker.com/linux/ubuntu ${VERSION_CODENAME} stable" \
    | sudo tee /etc/apt/sources.list.d/docker.list >/dev/null
  sudo apt-get update
  sudo apt-get install -y docker-ce docker-ce-cli containerd.io \
    docker-buildx-plugin docker-compose-plugin
fi

# Use sudo for docker if the current user cannot talk to the daemon
# yet (e.g. just added to the docker group in this same session).
if docker info >/dev/null 2>&1; then
  DOCKER=(docker)
else
  if ! id -nG "$USER" | grep -qw docker; then
    sudo usermod -aG docker "$USER" || true
    echo "==> Added $USER to the docker group (takes effect next login; using sudo for now)."
  fi
  DOCKER=(sudo docker)
fi

if ! "${DOCKER[@]}" compose version >/dev/null 2>&1; then
  echo "==> Installing Docker Compose plugin..."
  sudo apt-get update
  sudo apt-get install -y docker-compose-plugin
fi

# --- .env / ACE_TOKEN ---------------------------------------------------
if [[ -f .env ]]; then
  chmod 600 .env
  if ! grep -q '^ACE_TOKEN=.\+' .env; then
    echo "ERROR: .env exists but has no ACE_TOKEN value. Refusing to overwrite it." >&2
    echo "Edit $APP_DIR/.env yourself and set ACE_TOKEN to a long random value." >&2
    exit 1
  fi
  echo "==> .env already exists; keeping it (not overwritten)."
else
  if command -v openssl >/dev/null 2>&1; then
    TOKEN="$(openssl rand -hex 32)"
  else
    TOKEN="$(python3 -c 'import secrets; print(secrets.token_hex(32))')"
  fi
  umask 077
  cat > .env <<EOF
# Ace Web private config. Never commit this file.
ACE_TOKEN=$TOKEN
ACE_TTL_HOURS=6
ACE_MAX_CONCURRENT=2
# 0 = off. Optional guard so downloads cannot fill the whole disk.
# There is no per-file size limit.
ACE_DISK_QUOTA_GB=0
ACE_COOKIE_SECURE=1
EOF
  chmod 600 .env
  if [[ "${ACE_TOKEN_QUIET:-0}" == "1" ]]; then
    # Automation (deploy/configure.sh): never print the token to logs.
    echo "==> Generated ACE_TOKEN and stored it in $APP_DIR/.env (chmod 600, not printed)."
  else
    echo
    echo "=================================================================="
    echo "Your private ACE_TOKEN (shown once — save it in your password"
    echo "manager now; it is stored in $APP_DIR/.env, chmod 600):"
    echo
    echo "  $TOKEN"
    echo
    echo "=================================================================="
  fi
  unset TOKEN
fi

# --- Start + health check ----------------------------------------------
echo "==> Building and starting Ace Web (127.0.0.1:8765 only)..."
"${DOCKER[@]}" compose up -d --build

echo "==> Waiting for health check..."
for _ in $(seq 1 30); do
  if curl -fsS http://127.0.0.1:8765/healthz >/dev/null 2>&1; then
    echo "==> Healthy: $(curl -fsS http://127.0.0.1:8765/healthz)"
    break
  fi
  sleep 2
done
if ! curl -fsS http://127.0.0.1:8765/healthz >/dev/null 2>&1; then
  echo "ERROR: Ace Web did not become healthy. Logs:" >&2
  "${DOCKER[@]}" compose logs --tail=50 >&2 || true
  exit 1
fi

cat <<'NEXT'

Ace Web is running on this VM at http://127.0.0.1:8765 (localhost
only — not public). Next, private access from your iPhone:

  1. Install Tailscale on this VM:
       curl -fsSL https://tailscale.com/install.sh | sh
       sudo tailscale up
     Open the login URL and sign in (same account as your iPhone).
  2. Serve Ace to your tailnet only, with HTTPS:
       sudo tailscale serve --bg 8765
       tailscale serve status
     Use Serve, NEVER Funnel (Funnel = public internet).
  3. On the iPhone: install Tailscale, sign in, turn it on, open
     https://<this-machine>.<your-tailnet>.ts.net in Safari, log in
     with your ACE_TOKEN, Add to Home Screen, create the
     "Save with Ace" Shortcut. Full guides: deploy/aws-free.md
     (primary free route) and deploy/oracle-free.md (superseded).
NEXT
