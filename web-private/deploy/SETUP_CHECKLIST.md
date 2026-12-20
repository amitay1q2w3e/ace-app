# Ace Web private setup checklist

Free path: **Oracle Cloud Always Free ARM VM + Tailscale-only access**
from Amitay's iPhone. Everything that can be built without Amitay's
credentials is built; the holes below are exactly what remains.
Placeholder convention: values starting with `PLACEHOLDER_` must be
replaced before the step that uses them. Scripts refuse to run while
required placeholders are still present.

## ✅ Muse already did

- [x] Ace Web app: PWA + backend (`server.py`), Best/Smaller/Audio,
      MP4/M4A to Safari → Files → VLC, no per-file size cap,
      token login, progress, retry, TTL auto-delete. 9 unit tests.
- [x] `Dockerfile` + `docker-compose.yml` (localhost bind only).
- [x] `deploy/oracle-free.md` — full Oracle + Tailscale guide.
- [x] `deploy/install-oracle.sh` — idempotent VM installer
      (Docker, generated `ACE_TOKEN`, health check).
- [x] `deploy/configure.sh` — post-credentials automation
      (Tailscale up + Serve HTTPS, app up, smoke checks).
- [x] `deploy/terraform/` — OCI Always Free A1 + VCN + security
      list (SSH restricted, **no public app port**) with blank
      variable holes + `cloud-init.yaml`.
- [x] `deploy/ios-shortcut.md` — exact "Save with Ace" recipe.
- [x] `deploy/ci/web-private-tests.yml` — CI workflow template
      (hole: needs copying to `.github/workflows/`, see below).
- [x] `deploy/SECRETS.md` — which credentials exist and where
      they may live. **No real secrets anywhere in this repo.**

## 🙋 Amitay must do (only he can)

### 1. Oracle Cloud account
- [ ] Sign up for **Always Free** (real credit/debit card needed for
      identity verification; $0 if only Always Free resources).
- [ ] **Home region = Singapore** (`ap-singapore-1`). ⚠️ Cannot be
      changed later. Do not upgrade to a paid account.
- [ ] Create a **$1 budget alert** right after signup.
- [ ] Only ever create resources labelled **Always Free Eligible**.

### 2. Credentials/holes to fill (see SECRETS.md for safe channels)
- [ ] `OCI_TENANCY_OCID` — Console → Profile → Tenancy details.
      → goes in `deploy/terraform/terraform.tfvars` (local, gitignored)
        or Secure Vault. Not secret by itself, still don't post it.
- [ ] `OCI_USER_OCID` — Console → Profile → User settings.
      → same place as above.
- [ ] `OCI_COMPARTMENT_OCID` — usually the tenancy OCID (root
      compartment) unless you made a compartment. → tfvars.
- [ ] `OCI_FINGERPRINT` + OCI API private key — Console → Profile →
      API keys → Add API key. The **private key file stays on the
      machine running Terraform / in Secure Vault, never in chat,
      WhatsApp, Slack, or git.** Only its local path
      (`OCI_PRIVATE_KEY_PATH`) goes in tfvars.
- [ ] SSH key pair — generate `ssh-keygen -t ed25519`; **public**
      key path (`SSH_PUBLIC_KEY_PATH`) goes in tfvars, **private**
      key stays with Amitay / Secure Vault, backed up.
- [ ] `SSH_ALLOWED_CIDR` — Amitay's public IP as `x.x.x.x/32`
      (the only address allowed to SSH). → tfvars.
- [ ] `AVAILABILITY_DOMAIN` — optional; leave blank to auto-pick,
      fill from the console if capacity errors force a choice.

### 3. Tailscale
- [ ] Create a Tailscale account (free Personal plan is enough).
- [ ] Install Tailscale on the iPhone, sign in, turn it on.
- [ ] Admin console → DNS: enable **MagicDNS** and **HTTPS
      certificates** (needed for `tailscale serve` HTTPS URL).
- [ ] Generate a **Tailscale auth key** (Settings → Keys):
      reusable **off**, ephemeral **off**, pre-approved **on** if
      device approval is enabled. → goes ONLY into the server's
      `.env` (`TAILSCALE_AUTH_KEY`, chmod 600) or Secure Vault.
      Never send it in WhatsApp/chat/Slack. Expire it after use.
- [ ] Approve the VM device in the admin console if approval is on.

### 4. iPhone finishing touches (2 minutes, guided)
- [ ] Open the Ace tailnet URL in Safari, log in with `ACE_TOKEN`
      (generated on the server; retrieved via Secure Vault / SSH,
      never pasted into chat).
- [ ] Add to Home Screen as **Ace**.
- [ ] Create the **Save with Ace** Shortcut per
      `deploy/ios-shortcut.md` (unsigned `.shortcut` files don't
      import reliably on modern iOS, so this is a recipe, not a
      file — see that doc).
- [ ] Run the test checklist in `deploy/oracle-free.md` §5.

## 🤖 Muse does after credentials are provided

Once the holes above are filled through Secure Vault / local files
(never chat):

- [ ] Fill `terraform.tfvars` from the provided values, run
      `terraform init && terraform plan`, show Amitay the plan
      (confirm: A1.Flex ≤2 OCPU/12 GB, Always Free, SSH-only
      ingress, no 8765/80/443), then `terraform apply` on his OK.
      - If ARM capacity is out of stock: retry availability
        domain/time or 1 OCPU/6 GB; **never** paid shapes.
- [ ] SSH to the VM, verify cloud-init finished (Docker/Tailscale
      installed, repo cloned), run `deploy/configure.sh` with
      `TAILSCALE_AUTH_KEY` from the server `.env`:
      Tailscale up → `tailscale serve` HTTPS → app up → health,
      login, and validation smoke checks.
- [ ] Record the resulting `ACE_HOSTNAME`
      (`ace-web.<tailnet>.ts.net`) into the server `.env` and
      report the iPhone URL + Shortcut steps to Amitay.
- [ ] Verify from outside that nothing is public: app port closed,
      URL unreachable with Tailscale off (Amitay confirms on phone).
- [ ] Expire the used Tailscale auth key, confirm $1 budget alert
      exists, confirm billing shows $0 / Always Free only.
- [ ] Copy `deploy/ci/web-private-tests.yml` to
      `.github/workflows/` **if** GitHub permissions allow (the
      Muse GitHub App may lack the workflows permission — that
      copy may need Amitay/Code; documented hole, not a blocker).

## Placeholder index (exact names)

| Placeholder | Where it goes | Secret? |
|---|---|---|
| `OCI_TENANCY_OCID` | `terraform.tfvars` | No, keep private |
| `OCI_USER_OCID` | `terraform.tfvars` | No, keep private |
| `OCI_COMPARTMENT_OCID` | `terraform.tfvars` | No, keep private |
| `OCI_FINGERPRINT` | `terraform.tfvars` | No |
| `OCI_PRIVATE_KEY_PATH` | `terraform.tfvars` (path only) | **Key file: yes** |
| `OCI_REGION` | `terraform.tfvars`, default `ap-singapore-1` | No |
| `SSH_PUBLIC_KEY_PATH` | `terraform.tfvars` (path only) | No (public) |
| `SSH_ALLOWED_CIDR` | `terraform.tfvars` | No, keep private |
| `AVAILABILITY_DOMAIN` | `terraform.tfvars`, optional | No |
| `TAILSCALE_AUTH_KEY` | server `.env` / env only | **Yes** |
| `ACE_TOKEN` | generated on server, server `.env` | **Yes** |
| `ACE_HOSTNAME` | server `.env`, filled after Tailscale up | No |
| `ACE_REPO_URL` / `ACE_REPO_BRANCH` | tfvars / cloud-init template | No |
