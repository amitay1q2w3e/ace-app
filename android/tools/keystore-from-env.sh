#!/usr/bin/env bash
# Writes the release keystore and keystore.properties from environment variables (both ignored by git):
#   ACE_KEYSTORE_B64 (base64 of the .keystore), ACE_STORE_PASSWORD, ACE_KEY_ALIAS, ACE_KEY_PASSWORD
# Never prints the values.
set -euo pipefail
cd "$(dirname "$0")/.."
for v in ACE_KEYSTORE_B64 ACE_STORE_PASSWORD ACE_KEY_ALIAS ACE_KEY_PASSWORD; do
  [ -n "${!v:-}" ] || { echo "$v is not set"; exit 1; }
done
umask 077
printf '%s' "$ACE_KEYSTORE_B64" | base64 -d > ace-release.keystore
{
  echo "storeFile=ace-release.keystore"
  echo "storePassword=$ACE_STORE_PASSWORD"
  echo "keyAlias=$ACE_KEY_ALIAS"
  echo "keyPassword=$ACE_KEY_PASSWORD"
} > keystore.properties
echo "keystore.properties written"
