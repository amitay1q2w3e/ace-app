# Blank holes are filled in terraform.tfvars (copy from
# terraform.tfvars.example). Real values never go in git.
# See ../SETUP_CHECKLIST.md and ../SECRETS.md.

variable "tenancy_ocid" {
  description = "OCI_TENANCY_OCID — Console > Profile > Tenancy details."
  type        = string
  default     = "PLACEHOLDER_OCI_TENANCY_OCID"
}

variable "user_ocid" {
  description = "OCI_USER_OCID — Console > Profile > User settings."
  type        = string
  default     = "PLACEHOLDER_OCI_USER_OCID"
}

variable "compartment_ocid" {
  description = "OCI_COMPARTMENT_OCID — usually the tenancy OCID (root compartment)."
  type        = string
  default     = "PLACEHOLDER_OCI_COMPARTMENT_OCID"
}

variable "fingerprint" {
  description = "OCI_FINGERPRINT — fingerprint of the OCI API key."
  type        = string
  default     = "PLACEHOLDER_OCI_FINGERPRINT"
}

variable "private_key_path" {
  description = "OCI_PRIVATE_KEY_PATH — local path to the OCI API private key .pem. The key file itself never goes in git/chat."
  type        = string
  default     = "PLACEHOLDER_OCI_PRIVATE_KEY_PATH"
}

variable "region" {
  description = "OCI_REGION — home region chosen at signup. Singapore for Thailand/SE Asia; cannot be changed later."
  type        = string
  default     = "ap-singapore-1"
}

variable "ssh_public_key_path" {
  description = "SSH_PUBLIC_KEY_PATH — local path to the SSH public key (e.g. ~/.ssh/id_ed25519.pub)."
  type        = string
  default     = "PLACEHOLDER_SSH_PUBLIC_KEY_PATH"
}

variable "ssh_allowed_cidr" {
  description = "SSH_ALLOWED_CIDR — the only source allowed to SSH, as x.x.x.x/32 (Amitay's public IP). Never 0.0.0.0/0."
  type        = string
  default     = "PLACEHOLDER_SSH_ALLOWED_CIDR"

  validation {
    condition     = var.ssh_allowed_cidr != "0.0.0.0/0"
    error_message = "SSH must not be open to the world. Set ssh_allowed_cidr to your own IP as x.x.x.x/32."
  }
}

variable "availability_domain" {
  description = "AVAILABILITY_DOMAIN — optional. Leave empty to auto-pick the first AD; set explicitly when capacity errors force a choice."
  type        = string
  default     = ""
}

variable "instance_ocpus" {
  description = "A1.Flex OCPUs. Always Free total is 2; validation keeps this instance inside it."
  type        = number
  default     = 2

  validation {
    condition     = var.instance_ocpus >= 1 && var.instance_ocpus <= 2
    error_message = "Always Free ARM allowance is 2 OCPU total. Keep instance_ocpus between 1 and 2."
  }
}

variable "instance_memory_gb" {
  description = "A1.Flex memory GB. Always Free total is 12; validation keeps this instance inside it."
  type        = number
  default     = 12

  validation {
    condition     = var.instance_memory_gb >= 1 && var.instance_memory_gb <= 12
    error_message = "Always Free ARM allowance is 12 GB total. Keep instance_memory_gb between 1 and 12."
  }
}

variable "boot_volume_gb" {
  description = "Boot volume GB. Always Free block storage total is 200 GB; downloads auto-delete, so 100 is plenty."
  type        = number
  default     = 100

  validation {
    condition     = var.boot_volume_gb >= 50 && var.boot_volume_gb <= 200
    error_message = "Keep boot_volume_gb between 50 and 200 (Always Free block storage total)."
  }
}

variable "ace_repo_url" {
  description = "ACE_REPO_URL — git URL cloud-init clones on first boot."
  type        = string
  default     = "https://github.com/amitay1q2w3e/ace-app.git"
}

variable "ace_repo_branch" {
  description = "ACE_REPO_BRANCH — branch cloud-init checks out (PR branch until merged)."
  type        = string
  default     = "muse/ace-web-private"
}
