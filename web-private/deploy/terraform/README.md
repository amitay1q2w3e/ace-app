# Terraform — Oracle Always Free Ace Web VM

Provisions the free ARM VM + network for Ace Web. The app itself is
**not** exposed: security list allows SSH from Amitay's IP only,
Ace binds to 127.0.0.1, and the iPhone reaches it via Tailscale
Serve. Full context: [../oracle-free.md](../oracle-free.md),
holes/checklist: [../SETUP_CHECKLIST.md](../SETUP_CHECKLIST.md),
secrets rules: [../SECRETS.md](../SECRETS.md).

```bash
cd deploy/terraform
cp terraform.tfvars.example terraform.tfvars
# Fill every PLACEHOLDER hole in terraform.tfvars (never commit it).
terraform init
terraform plan    # Verify: A1.Flex <=2 OCPU/12GB, SSH-only ingress,
                  # no 8765/80/443, Always Free Eligible resources.
terraform apply   # Only on Amitay's OK after reviewing the plan.
```

Notes and holes:

- `terraform.tfvars` and `*.tfstate*` are gitignored and
  secret-bearing. Never commit or send them in chat.
- Home region defaults to `ap-singapore-1` and cannot be changed
  after Oracle signup.
- ARM capacity in Singapore is often out of stock: retry another
  `availability_domain`/time or 1 OCPU/6 GB. Never paid shapes.
- cloud-init installs Docker/Tailscale and clones the repo; it
  creates **no secrets**. After apply: SSH in, put
  `TAILSCALE_AUTH_KEY` in `~/ace-app/web-private/.env` (chmod 600),
  run `bash deploy/configure.sh`.
- If the ace-app repo becomes private, cloud-init's clone fails by
  design (no credentials in user-data). Clone manually over SSH or
  add a read-only deploy key then.
- Destroy everything: `terraform destroy`, then verify in the
  Oracle console that instance, boot volume, VCN, and billing ($0)
  are clean (see oracle-free.md §7).
- Validation status: syntax carefully reviewed; `terraform
  validate` runs in the CI template (`../ci/web-private-tests.yml`).
  It was not run locally when this was written (no Terraform in
  that VM) — run `terraform init -backend=false && terraform
  validate` before first real use.
