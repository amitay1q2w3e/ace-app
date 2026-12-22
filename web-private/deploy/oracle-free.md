# Ace Web — free private deployment: Oracle Always Free + Tailscale

> ⚠️ **Superseded / blocked (2026-12-20):** Oracle rejected
> Amitay's RedotPay prepaid card at signup, and a deletion request
> for the failed-signup/payment info was submitted via Oracle's
> Data Privacy Inquiry form and email-verified. Do not retry
> Oracle with that card. **Primary free route is now
> [aws-free.md](aws-free.md)** (AWS Free plan + Tailscale). This
> guide is kept for reference if a regular bank card exists later.

The originally chosen deployment for Amitay's private Ace Web: an **Oracle Cloud
Always Free ARM VM** running the Docker app bound to localhost only,
reached from the iPhone over **Tailscale** (private tailnet, HTTPS via
Tailscale Serve). **No public ports for the app, no public URL, $0**
as long as you only create Always Free resources.

> Facts checked 2026-12-20. Oracle's terms can change — re-read the
> labels in the console as you go. If anything stops saying
> **Always Free Eligible**, stop and do not create it.

What Always Free gives us (enough for one person):

- ARM Ampere A1: equivalent of **2 OCPU / 12 GB RAM total** free.
- **200 GB** block storage total, **10 TB/month** outbound transfer.
- Idle reclamation: an Always Free instance under ~20% CPU, network,
  and memory for 7 days **may be reclaimed** (see "Idle reclamation").

---

## 1. Oracle signup (Amitay must do this himself)

Nobody else can do this step: it needs your identity and your card.

1. Go to Oracle Cloud signup and create an **Always Free** account.
2. **Home region: choose Singapore** (closest to Thailand / Southeast
   Asia). ⚠️ **The home region cannot be changed later**, and Always
   Free ARM capacity is tied to it. Do not rush past this screen.
3. A **real credit/debit card is required for identity verification**,
   even though Always Free resources cost $0. Prepaid/virtual cards
   are often rejected. Oracle may place a small temporary hold.
4. **Do not click "Upgrade to Paid" / "Upgrade account"** at any
   point. Everything in this guide works on the free account, and
   upgrading removes the guardrail that keeps you at $0.
5. Immediately after signup, set a **budget alert at $1**:
   Console → Billing & Cost Management → Budgets → Create budget →
   alert threshold **$1** (and, if offered, 100% of $1), sent to your
   email. If you ever get this alert, something non-free exists —
   find and delete it.
6. Rule for every screen after this: **only create resources
   labelled "Always Free Eligible."** If a shape/size/option has no
   such label, it can cost money. Back out.

## 2. Create the ARM instance

Console → Compute → Instances → **Create instance**:

- **Name:** `ace-web`
- **Image:** Canonical **Ubuntu 24.04** (aarch64 / ARM build).
- **Shape:** **VM.Standard.A1.Flex** — set **2 OCPU / 12 GB RAM**
  (the full Always Free ARM allowance). Confirm the shape shows
  **Always Free Eligible** before continuing.
  - If capacity is unavailable at 2/12, try **1 OCPU / 6 GB** —
    still plenty for Ace Web (see "Capacity" below).
- **Boot volume:** default size is fine; you may raise it (e.g.
  100 GB) as long as your total block storage stays ≤ 200 GB and
  the volume stays Always Free Eligible. Downloads auto-delete
  after 6 hours, so huge disks are not needed.
- **Networking:** default VCN/subnet Oracle offers, assign a public
  IPv4 (needed for SSH and outbound Tailscale; the Ace app itself
  will **not** be exposed — it binds to 127.0.0.1 only).
  - Do **not** add ingress rules for port 8765 or 80/443.
  - SSH (22) is the only inbound port. If the console lets you
    restrict the source, restrict it to your own IP.
- **SSH key:** generate a key pair on your computer if you don't
  have one (`ssh-keygen -t ed25519`), paste the **public** key
  (`~/.ssh/id_ed25519.pub`) into the console. Keep the private key
  backed up somewhere safe (password manager / encrypted backup) —
  losing it means losing SSH access to the VM.
- Create, wait for **Running**, note the public IP.

### Capacity ("Out of host capacity")

Singapore ARM capacity is often out of stock. This is normal and
free-tier life. In order:

1. Retry in a **different availability domain** (if the region
   offers more than one) and at **different times of day**.
2. Try the smaller **1 OCPU / 6 GB** A1.Flex size.
3. Last resort: the Always Free AMD **VM.Standard.E2.1.Micro**
   (1 GB RAM). ⚠️ Weak fallback: Docker + ffmpeg merging can run
   out of memory, especially on Best quality. If you must use it,
   set `ACE_MAX_CONCURRENT=1` in `.env`, prefer **Smaller**
   quality, and expect slow/failing large merges. Prefer waiting
   for ARM capacity.
4. **Never** fix capacity by upgrading to a paid account or picking
   a paid shape without Amitay's explicit OK. Paid = real money.

## 3. Install Ace Web on the VM

SSH in (user is `ubuntu` on Oracle Ubuntu images):

```bash
ssh ubuntu@<PUBLIC-IP>
sudo apt-get update && sudo apt-get install -y git
git clone https://github.com/amitay1q2w3e/ace-app.git
cd ace-app
git checkout muse/ace-web-private   # until PR #12 is merged to main
cd web-private
bash deploy/install-vm.sh
```

The install script is idempotent (safe to re-run). It:

- installs Docker + the Compose plugin if missing,
- creates `.env` with a freshly generated `ACE_TOKEN` **only if
  `.env` does not exist** (it refuses to overwrite an existing
  one), `chmod 600`, and prints the token **once** in your
  terminal — copy it into your password manager immediately,
- builds and starts the app with Docker Compose,
- waits for `http://127.0.0.1:8765/healthz` to answer,
- prints the Tailscale next steps.

The app listens on **127.0.0.1:8765 only**. Nothing is public yet,
and nothing becomes public in the next step either.

## 4. Tailscale: private access from the iPhone

On the VM:

```bash
curl -fsSL https://tailscale.com/install.sh | sh
sudo tailscale up
```

Open the login URL it prints and sign in (same account you'll use
on the iPhone). Then expose Ace **to your tailnet only**, with
HTTPS:

```bash
sudo tailscale serve --bg 8765
tailscale serve status
```

This gives you a URL like `https://ace-web.<your-tailnet>.ts.net`
(MagicDNS + HTTPS certificates must be enabled in the Tailscale
admin console → DNS; Serve will tell you if they aren't).

⚠️ Use **Serve**, never **Funnel**. Funnel publishes to the public
internet; Serve is tailnet-only, which is the whole point.

On the iPhone:

1. Install **Tailscale** from the App Store, sign in with the same
   account, turn the VPN toggle **on**.
2. Open `https://ace-web.<your-tailnet>.ts.net` in **Safari**.
   You should see the Ace login. Enter the `ACE_TOKEN` from step 3.
3. Share → **Add to Home Screen** → name it **Ace**.
4. Create the **Save with Ace** Shortcut (Shortcuts app → **+**):
   - Settings (ⓘ): **Show in Share Sheet**, accept **URLs**/Text.
   - Action **URL Encode** → input: **Shortcut Input**.
   - Action **Text**: `https://ace-web.<your-tailnet>.ts.net/?url=`
     followed by the **URL Encoded Text** variable.
   - Action **Open URLs** → input: that Text.
   (Use your real tailnet hostname from `tailscale serve status`.)

Note: Tailscale must be **on** on the iPhone for Ace to load.
That's the trade for zero public exposure.

## 5. Test checklist (iPhone)

- [ ] Tailscale on → Ace URL loads in Safari, login with token works.
- [ ] Ace added to Home Screen and opens full-screen.
- [ ] Share a link from another app → **Save with Ace** → link is
      prefilled in Ace.
- [ ] Pick **Best** → progress runs → **Save file to Files** →
      file lands in Files (Safari → Downloads location).
- [ ] Open the file from **Files** in **VLC** — plays with sound.
- [ ] Repeat with **Audio only** → M4A in Files, plays in VLC.
- [ ] Try a large file — no size cap in Ace; only VM disk,
      bandwidth, and iPhone storage limit you.
- [ ] Turn Tailscale **off** → Ace URL no longer loads (proves it
      is not public). Turn it back on.

## 6. Day-to-day

**Updating yt-dlp** (do this first when downloads start failing —
sites change, extractors break):

```bash
cd ~/ace-app/web-private
docker compose build --pull --no-cache
docker compose up -d
curl http://127.0.0.1:8765/healthz
```

Also `git pull` in `~/ace-app` when the PR/branch updates, then
rebuild as above. Keep Ubuntu updated: `sudo apt-get update &&
sudo apt-get upgrade -y` occasionally, reboot if asked.

**Backups that matter** (no secret values in git/chat/Slack, ever):

- `~/ace-app/web-private/.env` — contains `ACE_TOKEN`. The token
  itself belongs in your password manager; the file stays `chmod
  600` on the VM and is never committed (`.gitignore` covers it).
- Your SSH **private** key backup (step 2).
- Nothing else: downloads auto-delete (6 h), the app is in git,
  the VM can be recreated from this guide in ~15 minutes.

**Idle reclamation, honestly:** Oracle may reclaim Always Free
instances that stay under ~20% CPU/network/memory for 7 days.
Ace Web used regularly (real downloads) is legitimate use and
normally keeps you clear. Do **not** run fake CPU-burning
"keepalive" jobs — that's abuse of the free tier and can get the
account terminated. If the VM is reclaimed anyway, recreate it
from this guide; you lose only the `.env` token (make a new one)
and any not-yet-downloaded files.

## 7. Shut it all down / delete everything

```bash
cd ~/ace-app/web-private
docker compose down -v        # stop app, delete download volume
sudo tailscale serve reset    # stop serving Ace on the tailnet
sudo tailscale logout
```

Then in the Oracle console: Compute → Instances → `ace-web` →
**Terminate**, and tick **delete the boot volume**. Afterwards
check Storage → Block Volumes and Networking → VCNs for leftovers
from this setup and delete them, then confirm Billing shows $0
and no Always Free resources remain. Remove the machine from the
Tailscale admin console too.
