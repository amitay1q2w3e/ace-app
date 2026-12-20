# Secrets handling — Ace Web private deployment

Rule: **credentials live in Secure Vault or in the server's `.env`
(chmod 600) only. Never in WhatsApp, chat, Slack, email, or git.**
If a secret is ever pasted into any of those, treat it as leaked:
revoke/rotate it immediately, then continue.

## Credentials that will be needed

| Credential | Created by | Lives in | Notes |
|---|---|---|---|
| AWS account login (+ card if AWS asks) | Amitay | Amitay only | Muse never needs the password or card. Free-plan route: see `aws-free.md`. |
| AWS EC2 key pair `.pem` | Amitay in EC2 console (downloaded once) | Amitay's machine / Secure Vault, backed up | Never in chat/git. Losing it = losing SSH. |
| Oracle account login + card | Amitay | Amitay only | Route blocked 2026-12-20 (prepaid card rejected; deletion request submitted + verified). Kept for reference. |
| OCI API private key (`.pem`) | Amitay in OCI console | Machine running Terraform, or Secure Vault | Only its **path** (`OCI_PRIVATE_KEY_PATH`) goes in `terraform.tfvars`. |
| OCI fingerprint / OCIDs | OCI console | `terraform.tfvars` (gitignored) | Identifiers, not passwords — still keep out of public posts. |
| SSH private key | Amitay (`ssh-keygen`) | Amitay's machine / Secure Vault, backed up | Only the **public** key goes to Oracle/Terraform. |
| Tailscale auth key | Amitay in Tailscale admin | Server `.env` (`TAILSCALE_AUTH_KEY`, chmod 600) or Secure Vault | Single-use (reusable off), expire/delete after the VM joins. |
| `ACE_TOKEN` | Generated **on the server** by `install-vm.sh` | Server `.env` (chmod 600) + Amitay's password manager | Printed once to the install terminal, or not at all in automation mode (`ACE_TOKEN_QUIET=1`). Retrieve via SSH/Secure Vault, never via chat. |

## Never send in chat (WhatsApp / Slack / Muse chat / email)

- AWS/Oracle password, card number, or one-time codes.
- AWS EC2 key pair `.pem` contents.
- OCI API private key contents.
- SSH private key contents.
- Tailscale auth key.
- `ACE_TOKEN` value.
- Terraform state files (`*.tfstate` — they contain sensitive data)
  or a filled `terraform.tfvars`.

Safe to share in chat: that a step is done, error messages with
secrets removed, the tailnet hostname (`ace-web.<tailnet>.ts.net`
only resolves inside the tailnet), PR links, and placeholder names.

## How Muse receives access

Through the Secure Vault / approved credential flows, or by Amitay
placing files on the target machine himself and telling Muse the
path. Muse then uses them in place (Terraform, SSH, server `.env`)
without echoing values into chat, logs, commits, or Slack.
Scripts in this folder follow the same rule: secrets come from the
environment or `.env` (chmod 600), are never committed, and
`configure.sh` refuses to run while placeholder values remain.

## Rotation / revocation

- `ACE_TOKEN`: edit server `.env`, `docker compose up -d`, log in
  again on the iPhone. Old sessions die with the old token.
- Tailscale auth key: delete in admin console after use; remove
  the VM device there to cut its access instantly.
- AWS key pair: delete in EC2 → Key pairs (and remove the public key from the instance) / terminate the instance.
- OCI API key: delete in Console → Profile → API keys.
- SSH key: remove the public key from the instance
  (`~/.ssh/authorized_keys`) / recreate the instance.
