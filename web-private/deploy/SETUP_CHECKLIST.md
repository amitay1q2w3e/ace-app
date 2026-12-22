# Ace Web private setup checklist

Free path: **AWS Free plan EC2 + Tailscale-only access** from
Amitay's iPhone (full guide: `deploy/aws-free.md`). Everything that
can be built without Amitay's credentials is built; the holes below
are exactly what remains. Placeholder convention: values starting
with `PLACEHOLDER_` must be replaced before the step that uses
them. Scripts refuse to run while required placeholders are present.

> **Oracle route blocked (2026-12-20):** Oracle rejected Amitay's
> RedotPay prepaid/crypto card at Always Free signup. A deletion
> request for the failed-signup/payment info was submitted via
> Oracle's Data Privacy Inquiry form ("Delete My Information") and
> email-verified; Oracle Privacy review is pending, deletion not
> yet confirmed. Do not retry Oracle with that card.
> `oracle-free.md` + `terraform/` are reference-only now.
> Fallbacks if AWS also blocks: Back4app Containers free test
> (no card, 256 MB RAM — verify limits with a 1–2 GB file) or a
> ~$5–8/month VPS (exact total + Amitay's explicit OK before any
> payment).

## ✅ Muse already did

- [x] Ace Web app: PWA + backend (`server.py`), full APK parity
      (Check link, search, queue pause/resume, library, playlists,
      cover art, music player), MP4/M4A to Safari → Files → VLC,
      no per-file size cap, token login, TTL auto-delete.
      25 unit tests.
- [x] `Dockerfile` + `docker-compose.yml` (localhost bind only).
- [x] `deploy/aws-free.md` — AWS Free plan + Tailscale guide
      (signup stop-rules, sizing, cost traps, migration deadline).
- [x] `deploy/install-vm.sh` — generalized idempotent VM installer
      (any Ubuntu, ARM/x86; Docker, generated `ACE_TOKEN`, health
      check). `deploy/install-oracle.sh` kept as a wrapper.
- [x] `deploy/configure.sh` — post-credentials automation
      (Tailscale up + Serve HTTPS, app up, smoke checks).
- [x] `deploy/ios-shortcut.md` — exact "Save with Ace" recipe.
- [x] `deploy/ci/web-private-tests.yml` — CI workflow template
      (hole: needs copying to `.github/workflows/`, see below).
- [x] `deploy/SECRETS.md` — which credentials exist and where
      they may live. **No real secrets anywhere in this repo.**
- [x] Oracle deletion request submitted + verified (above);
      watching Amitay's inbox for Oracle Privacy's reply.

## 🙋 Amitay must do (only he can)

### 1. AWS account (Free plan)
- [ ] Create a **new** AWS account himself, choose the **Free
      plan** (up to $200 credits / 6 months; payment method
      reportedly not required for most new customers).
- [ ] If a card is requested and **rejected: STOP**, do not retry
      or open another account; screenshot the error (no card
      digits) and tell Muse → pivot to Back4app/VPS fallback.
- [ ] Enable **MFA** on the root user right after signup.
- [ ] Complete the console's **onboarding tasks** to earn the
      second $100 in credits; note balance + expiry in §4 table.
- [ ] Create a **budget alert** (e.g. $5 actual) in Billing →
      Budgets. Any alert = tell Muse before doing anything else.
- [ ] Never upgrade to the Paid plan or approve spending without
      an explicit decision; Free plan cannot auto-charge.

### 2. Launch the instance (guided, ~10 minutes)
- [ ] Region: **eu-north-1 (project selected Region; resources only there)
      Thailand `ap-southeast-7` (opt-in; smaller catalogue).
      One region only.
- [ ] Ubuntu 24.04 LTS AMI, architecture matching the type:
      `t4g.small` ARM64 recommended (`t4g.medium` only if needed,
      `t3.small` x86 fallback). Check the console cost estimate
      stays well under ~$30/month of credit burn.
- [ ] New **ED25519 key pair**; `.pem` downloaded once, backed up
      in password manager / Secure Vault. Never in chat/git.
- [ ] Security group: **SSH 22 from My IP only**
      (`PLACEHOLDER_SSH_ALLOWED_CIDR`). No 80/443/8765 inbound,
      nothing "Anywhere".
- [ ] Storage **40 GB gp3** (30–50 GB range); auto-assign public
      IPv4 on; **no Elastic IP**, no NAT gateway.
- [ ] Record: `PLACEHOLDER_AWS_REGION`,
      `PLACEHOLDER_AWS_INSTANCE_TYPE`, `PLACEHOLDER_AWS_PUBLIC_IP`
      (public IP changes on stop/start; Tailscale hostname is the
      stable address).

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

### 4. Credit/expiry tracking (fill at setup, review weekly)
- [ ] `PLACEHOLDER_AWS_START_DATE` — account creation date.
- [ ] `PLACEHOLDER_AWS_CREDITS` — credits granted (target $200).
- [ ] `PLACEHOLDER_AWS_EXPIRY_DATE` — plan/credit expiry
      (start + 6 months).
- [ ] Migration deadline = expiry **minus 2 weeks**; reminder set
      (calendar / Muse scheduled check) at setup time.
- [ ] Weekly: Billing → Credits + cost breakdown; burn should be
      ~$18–25/month. Surprise line item → tell Muse same day.

### 5. iPhone finishing touches (2 minutes, guided)
- [ ] Open the Ace tailnet URL in Safari, log in with `ACE_TOKEN`
      (generated on the server; retrieved via Secure Vault / SSH,
      never pasted into chat).
- [ ] Add to Home Screen as **Ace**.
- [ ] Create the **Save with Ace** Shortcut per
      `deploy/ios-shortcut.md`.
- [ ] Run the test checklist in `deploy/aws-free.md` §6.

## 🤖 Muse does after credentials are provided

Once the holes above are filled through Secure Vault / local files
(never chat):

- [ ] SSH to the instance (key via Secure Vault / Amitay's machine),
      clone repo, checkout branch, run `deploy/install-vm.sh`,
      then `deploy/configure.sh` with `TAILSCALE_AUTH_KEY` from
      the server `.env`: Tailscale up → `tailscale serve` HTTPS →
      app up → health, login, and validation smoke checks.
- [ ] Record `ACE_HOSTNAME` (`ace-web.<tailnet>.ts.net`) into the
      server `.env`; report iPhone URL + Shortcut steps to Amitay.
- [ ] Verify nothing is public: app port closed, URL unreachable
      with Tailscale off (Amitay confirms on phone), security
      group has SSH-from-his-IP only.
- [ ] Expire the used Tailscale auth key; confirm budget alert
      exists; confirm credit balance/expiry recorded and the
      migration-deadline reminder is set.
- [ ] Copy `deploy/ci/web-private-tests.yml` to
      `.github/workflows/` **if** GitHub permissions allow (the
      Muse GitHub App may lack the workflows permission — that
      copy may need Amitay/Code; documented hole, not a blocker).

## Placeholder index (exact names)

| Placeholder | Where it goes | Secret? |
|---|---|---|
| `PLACEHOLDER_AWS_REGION` | checklist/tracker (`eu-north-1`) | No |
| `PLACEHOLDER_AWS_INSTANCE_TYPE` | checklist/tracker (`t4g.small`) | No |
| `PLACEHOLDER_AWS_PUBLIC_IP` | SSH target only; changes on stop/start | No, keep private |
| `PLACEHOLDER_SSH_ALLOWED_CIDR` | EC2 security group (`x.x.x.x/32`) | No, keep private |
| AWS key pair `.pem` | Amitay's machine / Secure Vault | **Yes** |
| `PLACEHOLDER_AWS_START_DATE` / `PLACEHOLDER_AWS_CREDITS` / `PLACEHOLDER_AWS_EXPIRY_DATE` | credit tracking table | No |
| `TAILSCALE_AUTH_KEY` | server `.env` / env only | **Yes** |
| `ACE_TOKEN` | generated on server, server `.env` | **Yes** |
| `ACE_HOSTNAME` | server `.env`, filled after Tailscale up | No |

Oracle placeholders (`OCI_*`, Terraform tfvars) are retired with
the blocked Oracle route; see `deploy/terraform/README.md` if that
route ever revives with a regular bank card.
