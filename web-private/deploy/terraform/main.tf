# Ace Web — Oracle Cloud Always Free ARM VM, Tailscale-only access.
#
# Creates: VCN + internet gateway + route table + subnet + security
# list (SSH from Amitay's IP only; NO public app port — Ace binds to
# 127.0.0.1 and is reached over Tailscale Serve) + one A1.Flex
# instance (validated to stay inside the Always Free 2 OCPU/12 GB).
#
# Holes: fill terraform.tfvars (see terraform.tfvars.example).
# State files are secret-bearing: never commit *.tfstate* or tfvars.
# Before apply, confirm in the plan/console that every resource is
# Always Free Eligible. Never upgrade to a paid account for capacity.

terraform {
  required_version = ">= 1.5"
  required_providers {
    oci = {
      source  = "oracle/oci"
      version = ">= 5.0"
    }
  }
}

provider "oci" {
  tenancy_ocid     = var.tenancy_ocid
  user_ocid        = var.user_ocid
  fingerprint      = var.fingerprint
  private_key_path = var.private_key_path
  region           = var.region
}

data "oci_identity_availability_domains" "ads" {
  compartment_id = var.tenancy_ocid
}

data "oci_core_images" "ubuntu_arm" {
  compartment_id           = var.compartment_ocid
  operating_system         = "Canonical Ubuntu"
  operating_system_version = "24.04"
  shape                    = "VM.Standard.A1.Flex"
  sort_by                  = "TIMECREATED"
  sort_order               = "DESC"
}

locals {
  availability_domain = var.availability_domain != "" ? var.availability_domain : data.oci_identity_availability_domains.ads.availability_domains[0].name
}

resource "oci_core_vcn" "ace" {
  compartment_id = var.compartment_ocid
  cidr_block     = "10.0.0.0/16"
  display_name   = "ace-web-vcn"
  dns_label      = "aceweb"
}

resource "oci_core_internet_gateway" "ace" {
  compartment_id = var.compartment_ocid
  vcn_id         = oci_core_vcn.ace.id
  display_name   = "ace-web-igw"
  enabled        = true
}

resource "oci_core_route_table" "ace" {
  compartment_id = var.compartment_ocid
  vcn_id         = oci_core_vcn.ace.id
  display_name   = "ace-web-rt"

  route_rules {
    destination       = "0.0.0.0/0"
    destination_type  = "CIDR_BLOCK"
    network_entity_id = oci_core_internet_gateway.ace.id
  }
}

resource "oci_core_security_list" "ace" {
  compartment_id = var.compartment_ocid
  vcn_id         = oci_core_vcn.ace.id
  display_name   = "ace-web-sl"

  # Outbound: needed for apt/Docker/yt-dlp/Tailscale. Tailscale works
  # outbound (DERP relay fallback); no inbound app ports are opened.
  egress_security_rules {
    protocol    = "all"
    destination = "0.0.0.0/0"
    description = "Outbound only (updates, downloads, Tailscale)"
  }

  # Inbound: SSH from Amitay's IP only. Deliberately NO 8765/80/443:
  # Ace is localhost-only behind Tailscale Serve.
  ingress_security_rules {
    protocol    = "6" # TCP
    source      = var.ssh_allowed_cidr
    description = "SSH from Amitay only"

    tcp_options {
      min = 22
      max = 22
    }
  }
}

resource "oci_core_subnet" "ace" {
  compartment_id    = var.compartment_ocid
  vcn_id            = oci_core_vcn.ace.id
  cidr_block        = "10.0.1.0/24"
  display_name      = "ace-web-subnet"
  dns_label         = "ace"
  route_table_id    = oci_core_route_table.ace.id
  security_list_ids = [oci_core_security_list.ace.id]
}

resource "oci_core_instance" "ace" {
  compartment_id      = var.compartment_ocid
  availability_domain = local.availability_domain
  display_name        = "ace-web"
  shape               = "VM.Standard.A1.Flex"

  shape_config {
    ocpus         = var.instance_ocpus
    memory_in_gbs = var.instance_memory_gb
  }

  source_details {
    source_type             = "image"
    source_id               = data.oci_core_images.ubuntu_arm.images[0].id
    boot_volume_size_in_gbs = var.boot_volume_gb
  }

  create_vnic_details {
    subnet_id        = oci_core_subnet.ace.id
    assign_public_ip = true # For SSH + outbound; app port stays closed.
    hostname_label   = "ace-web"
  }

  metadata = {
    ssh_authorized_keys = file(var.ssh_public_key_path)
    user_data = base64encode(templatefile("${path.module}/cloud-init.yaml", {
      ace_repo_url    = var.ace_repo_url
      ace_repo_branch = var.ace_repo_branch
    }))
  }

  # Capacity errors ("Out of host capacity") are common for free ARM
  # in Singapore: retry another availability_domain / time, or
  # 1 OCPU / 6 GB. Never switch to a paid shape to get capacity.
}

output "instance_public_ip" {
  description = "Public IP for SSH only. Ace itself is not reachable here."
  value       = oci_core_instance.ace.public_ip
}

output "ssh_command" {
  description = "SSH in, then run deploy/configure.sh (see SETUP_CHECKLIST.md)."
  value       = "ssh ubuntu@${oci_core_instance.ace.public_ip}"
}

output "next_steps" {
  description = "What happens after apply."
  value       = "Wait for cloud-init, SSH in, put TAILSCALE_AUTH_KEY in ~/ace-app/web-private/.env (chmod 600), run: cd ~/ace-app/web-private && bash deploy/configure.sh"
}
