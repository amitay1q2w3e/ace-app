# Ace Web — free private deployment: AWS Free plan + Tailscale

**Primary free route as of 2026-12-20.** Oracle Always Free is
blocked for Amitay: Oracle rejected his RedotPay prepaid/crypto
card at signup (Oracle does not accept virtual/prepaid/single-use
cards), and a deletion request for the failed-signup/payment info
was submitted via Oracle's Data Privacy Inquiry form on 2026-12-20
and email-verified ("Verification Complete — request submitted").
Do not retry Oracle with that card. `deploy/oracle-free.md` is kept
for reference only.

The AWS plan: a small Ubuntu EC2 instance running the Docker app
bound to localhost only, reached from the iPhone over **Tailscale**
(private tailnet, HTTPS via Tailscale Serve). **No public app port,
no public URL.** The instance's public IP exists only for SSH and
outbound traffic.

> Facts checked 2026-12-20 from AWS's Free Tier FAQ and pricing
> pages. AWS terms/prices can change — **verify every number in the
> console as you go**, and stop if what you see differs from this
> guide. Nothing here authorizes spending: if a step asks for money
> beyond the credits, stop and tell Muse.

## What "AWS Free" actually is (read first)

- New AWS accounts can choose a **Free plan**: up to **$200 in
  credits** ($100 at signup + up to $100 more for completing
  onboarding tasks) for **6 months**. A payment method is reportedly
  **not required for most new customers** on this plan — which is
  exactly why it may work where Oracle/GCP/Azure (card mandatory,
  prepaid rejected) did not.
- The Free plan **cannot auto-charge you**. When the 6 months end
  or the credits run out (whichever first), the account closes;
  data is kept for a grace period (reportedly 90 days) and then
  deleted. **This is a 6-month bridge, not a forever home** — see
  "Credit/expiry tracking + migration" below. Plan the move before
  month 6, not after.
- It must be a **genuinely new** AWS customer account. Do not create
  multiple accounts to farm credits — that violates AWS terms and
  can get everything closed.
- Budget math: $200 over 6 months ≈ **$33/month ceiling**. The
  setup below targets roughly **$18–25/month** of credit burn
  (small instance + disk + public IPv4 + modest egress), so the
  full $200 plausibly lasts the 6 months. **Earning the second
  $100 matters** — $100 alone likely runs out early.
- Data transfer out: **100 GB/month free** to the internet, then
  roughly **$0.09/GB** from credits. Every file Ace downloads is
  fetched by the server and then sent to your iPhone, so heavy
  large-file use eats egress. Watch it in Billing.

Fallbacks if AWS also blocks signup: test **Back4app Containers**
free tier (no card; only 256 MB RAM, US region, unpublished
disk/timeout limits — test with a 1–2 GB file before trusting it),
or a **~$5–8/month VPS** (e.g. Vultr Singapore, hourly billing;
confirm the exact checkout total/term and get Amitay's explicit OK
before paying anything).

---

## 1. Create the AWS account (Amitay must do this himself)

Nobody else can do this step: it needs your identity, email, and
phone. Muse never needs your AWS password.

1. Go to AWS and create a new account. Choose the **Free plan**
   when offered (not the Paid plan).
2. Use an email you control long-term; verify email + phone.
3. **Payment method:** if the Free plan lets you skip it, skip it.
   - If AWS asks for a card and accepts your RedotPay, fine — but
     understand the Free plan still should not charge beyond
     credits; check the plan terms on screen before confirming.
   - **If the card is rejected: STOP. Do not keep retrying, do not
     try variations, do not open a second account.** Screenshot the
     error (no card digits visible) and tell Muse. We pivot to
     Back4app test / VPS fallback instead.
4. Immediately after signup:
   - Turn on **MFA** for the root user (Console → IAM → root MFA).
     Do not use the root user day-to-day after this.
   - Complete the **onboarding tasks** the console lists to earn
     the second $100 in credits (typical tasks include launching
     an EC2 instance and creating a budget — do exactly what your
     console shows; that also covers steps below). Track which
     tasks are done in the checklist.
   - Create a **budget alert**: Console → Billing → Budgets →
     Create budget → monthly cost budget, alert at a low threshold
     (e.g. **$5 actual** and, if offered, a forecast alert). Any
     alert means credit burn is faster than planned — tell Muse.
   - Note your **credit balance and expiry date** (Billing →
     Credits) in the tracking table in §7.

## 2. Pick the region

- **Singapore `ap-southeast-1`** — recommended default: closest
  full-featured region to Thailand/Southeast Asia, all instance
  types available.
- **Thailand `ap-southeast-7`** — also possible, but it is an
  opt-in region (Console → account → regions → enable) with a
  smaller instance catalogue; if the instance type below is not
  offered there, use Singapore instead of upsizing.
- Pick **one** region and do everything there. Resources in other
  regions still burn credits and are easy to forget. If the
  console ever shows resources in a region you did not choose,
  stop and check.

## 3. Launch the instance

Console → EC2 → **Launch instance**:

- **Name:** `ace-web`
- **AMI:** **Ubuntu Server 24.04 LTS**. ⚠️ Architecture must match
  the instance type: **ARM64** AMI for `t4g.*`, **x86_64** AMI for
  `t3.*`. A mismatch will not boot.
- **Instance type (pick one, smallest first):**
  - `t4g.small` (ARM, 2 vCPU / 2 GB RAM) — recommended start.
    Ace remuxes rather than transcodes, so this is enough for one
    person; set `ACE_MAX_CONCURRENT=1` if merges feel tight.
  - `t4g.medium` (ARM, 2 vCPU / 4 GB) — only if `t4g.small`
    struggles; burns credits roughly twice as fast.
  - `t3.small` (x86 equivalent) if ARM types are unavailable in
    your region.
  - Do **not** pick anything bigger "just in case" — size is the
    main credit burn. Before launching, check the console's cost
    estimate: instance + disk + public IPv4 should stay well under
    ~$30/month. If it doesn't, stop and tell Muse.
- **Key pair:** create a new **ED25519** key pair, download the
  `.pem` private key **once** (AWS will not show it again), and
  back it up in your password manager / Secure Vault. **Never send
  it in WhatsApp/chat/Slack or commit it to git.** Losing it means
  losing SSH access.
- **Network / security group:** create a new security group with
  exactly one inbound rule:
  - **SSH (22), source: My IP** (`PLACEHOLDER_SSH_ALLOWED_CIDR`,
    your public IP as `x.x.x.x/32`).
  - **No inbound 80, 443, or 8765. No "Anywhere" rules.** The Ace
    app binds to 127.0.0.1 and is reached only via Tailscale.
  - Outbound: leave default (all) — yt-dlp and Tailscale need it.
  - If your IP changes (travel!), SSH stops working until you edit
    the rule to your new IP in the console. That's expected and
    safe; never "fix" it by opening SSH to the world.
- **Storage:** **40 GB gp3** root volume (30–50 GB is the sane
  range; downloads auto-delete, Keep/playlist files are the only
  long-lived data). Note whether "Delete on termination" is
  checked — either is fine, but remember it for §8 cleanup so no
  orphan volume keeps burning credits.
- **Public IP:** auto-assign public IPv4 **on** (needed for SSH +
  outbound). Do **not** allocate an Elastic IP — it is charged
  hourly and Ace does not need a stable public address (the
  Tailscale hostname is the stable address). Note: the public IP
  changes if you stop/start the instance; only SSH cares.
- Launch, wait for **Running** + status checks passed, note the
  public IP (`PLACEHOLDER_AWS_PUBLIC_IP`).

## 4. Install Ace Web on the instance

SSH in (user is `ubuntu` on Ubuntu AMIs; key file stays on your
machine / Secure Vault):

```bash
chmod 400 /path/to/ace-web-key.pem
ssh -i /path/to/ace-web-key.pem ubuntu@<PUBLIC-IP>
sudo apt-get update && sudo apt-get install -y git
git clone https://github.com/amitay1q2w3e/ace-app.git
cd ace-app
git checkout muse/ace-web-private   # until PR #12 is merged to main
cd web-private
bash deploy/install-vm.sh
```

`deploy/install-vm.sh` is the generalized installer (any Ubuntu
VM, ARM or x86; `deploy/install-oracle.sh` is now just a wrapper
kept for old references). It is idempotent and:

- installs Docker + the Compose plugin if missing,
- creates `.env` with a generated `ACE_TOKEN` **only if `.env`
  does not exist** (never overwrites), `chmod 600`, token printed
  **once** to your terminal — save it in your password manager
  immediately; never paste it into chat,
- builds/starts the app on **127.0.0.1:8765 only** and
  health-checks it,
- prints the Tailscale next steps.

## 5. Tailscale: private access from the iPhone

Either run the post-credentials automation
(`bash deploy/configure.sh`, with `TAILSCALE_AUTH_KEY` placed only
in the server `.env` chmod 600 or the environment — see
`deploy/SECRETS.md`), or do it manually on the instance:

```bash
curl -fsSL https://tailscale.com/install.sh | sh
sudo tailscale up
sudo tailscale serve --bg 8765
tailscale serve status
```

Sign in with the same Tailscale account as the iPhone (free
Personal plan is enough; enable **MagicDNS** and **HTTPS
certificates** in the admin console → DNS). You get a URL like
`https://ace-web.<your-tailnet>.ts.net`.

⚠️ Use **Serve**, never **Funnel**. Funnel publishes to the public
internet; Serve is tailnet-only, which is the whole point.

On the iPhone:

1. Install **Tailscale**, sign in, turn the VPN toggle **on**.
2. Open `https://ace-web.<your-tailnet>.ts.net` in **Safari**, log
   in with `ACE_TOKEN`.
3. Share → **Add to Home Screen** → name it **Ace**.
4. Create the **Save with Ace** Shortcut per
   `deploy/ios-shortcut.md`, using your real tailnet hostname.

## 6. Test checklist (iPhone)

- [ ] Tailscale on → Ace URL loads in Safari, token login works.
- [ ] Added to Home Screen, opens full-screen.
- [ ] Share a link → **Save with Ace** → link prefilled in Ace.
- [ ] **Check link** shows title/formats; pick **Best** → queue
      progress → **Save file to Files**.
- [ ] Open the file from **Files** in **VLC** — plays with sound.
- [ ] **Audio only** → M4A in Files with cover art, plays in VLC.
- [ ] Pause a download mid-way, resume it, confirm it completes.
- [ ] Try a large file — no size cap in Ace; instance disk,
      egress credits, and iPhone storage are the real limits.
- [ ] Turn Tailscale **off** → Ace URL no longer loads (proves it
      is not public). Turn it back on.
- [ ] From another network, confirm ports 8765/80/443 on the
      public IP do not answer (only SSH, only from your IP).

## 7. Credit/expiry tracking + migration (do not skip)

Fill this in at setup (placeholders only in git; real dates in
your password manager / Muse's tracker, no secrets):

| Item | Value |
|---|---|
| Account created | `PLACEHOLDER_AWS_START_DATE` |
| Credits granted | `PLACEHOLDER_AWS_CREDITS` (target $200) |
| Credit/plan expiry | `PLACEHOLDER_AWS_EXPIRY_DATE` (start + 6 months) |
| Region / instance | `PLACEHOLDER_AWS_REGION` / `PLACEHOLDER_AWS_INSTANCE_TYPE` |
| Migration deadline | expiry **minus 2 weeks** |

- **Weekly (2 minutes):** Billing → Credits + cost breakdown.
  Confirm burn matches the plan (~$18–25/month). Investigate any
  surprise line item immediately — see cost traps below.
- **Set a reminder now** for the migration deadline (calendar /
  Muse scheduled check), not for the expiry day. When it fires,
  choose the next home with time to spare: ~$5 VPS, Back4app if
  its test passed, Oracle if a regular bank card exists by then,
  or a home machine + Tailscale. Moving is easy: the app is in
  git, only `.env` (token) and Kept/playlist files need copying.
- If credits will run out **before** month 6 at the current burn,
  shrink first (smaller instance, less egress, delete snapshots)
  and move the migration deadline up. Never upgrade to the Paid
  plan or add spending without Amitay's explicit OK.

### Cost traps (what quietly burns credits)

- **Public IPv4 address:** charged hourly (~$3.65/month) even
  though the instance is "free". Already counted in the budget;
  an extra Elastic IP would double it — don't allocate one.
- **Egress beyond 100 GB/month:** ~$0.09/GB. A few huge downloads
  a week is fine; mirroring a film library is not.
- **EBS volume + snapshots:** the 40 GB gp3 disk bills monthly
  even when the instance is **stopped**. Snapshots/AMIs you create
  bill too, and survive instance termination.
- **Stopped ≠ free:** stopping pauses instance compute billing but
  disk (and any Elastic IP) keeps burning. Terminate when done.
- **Forgotten resources:** a second instance, a volume in another
  region, a NAT gateway (never create one — it is expensive and
  Ace does not need it), load balancers, or CloudWatch extras.
  Billing → cost breakdown by service/region is the truth.
- **Onboarding-task leftovers:** if a credit task made you create
  something (bucket, database, etc.), delete it after the credit
  lands unless this guide uses it.

## 8. Day-to-day

**Updating yt-dlp** (first move when downloads start failing):

```bash
cd ~/ace-app/web-private
docker compose build --pull --no-cache
docker compose up -d
curl http://127.0.0.1:8765/healthz
```

Also `git pull` when the branch updates, keep Ubuntu patched
(`sudo apt-get update && sudo apt-get upgrade -y`), reboot if
asked (public IP may change; Tailscale hostname will not).

**Backups that matter:** `.env`/`ACE_TOKEN` (password manager;
file stays chmod 600, never committed), SSH private key backup,
and any Kept/playlist files you care about (they live only on
this disk — download them to Files if they matter). Everything
else is recreatable from git + this guide.

## 9. Shut it all down / delete everything

```bash
cd ~/ace-app/web-private
docker compose down -v        # stop app, delete download volume
sudo tailscale serve reset
sudo tailscale logout
```

Then in the AWS console (same region!): EC2 → Instances →
`ace-web` → **Terminate**. Afterwards verify and delete leftovers:
EBS volumes, snapshots/AMIs, Elastic IPs, and the `ace-web`
security group/key pair if no longer needed. Remove the machine
from the Tailscale admin console. Finally check Billing over the
next day or two: burn should drop to $0 (disk/IP leftovers are
the usual reason it doesn't). Closing the AWS account itself is
optional and Amitay's call — do it only once migration is done
and nothing else lives there.
