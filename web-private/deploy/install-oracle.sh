#!/usr/bin/env bash
# Superseded wrapper, kept so old docs/commands keep working.
# The installer was generalized to deploy/install-vm.sh (any Ubuntu
# VM: AWS EC2, Oracle, VPS). Oracle route is currently blocked —
# see deploy/aws-free.md for the primary free route.
set -euo pipefail
exec bash "$(dirname "$0")/install-vm.sh" "$@"
