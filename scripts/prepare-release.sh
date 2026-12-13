#!/usr/bin/env bash
set -euo pipefail

: "${MJ_BANK_KEYSTORE_BASE64:?Configure the signing environment}"
: "${MJ_BANK_CERT_SHA256:?Configure the release certificate fingerprint}"
: "${GITHUB_RUN_NUMBER:?Run in the Android workflow}"
workspace="$(mktemp -d)"
trap 'rm -rf "$workspace"' EXIT
export MJ_BANK_KEYSTORE="$workspace/release.jks"
printf '%s' "$MJ_BANK_KEYSTORE_BASE64" | base64 --decode > "$MJ_BANK_KEYSTORE"
unset MJ_BANK_KEYSTORE_BASE64

version_name="$(sed -n 's/^mjBankVersionName=//p' gradle.properties)"
version_code=$((1000 + GITHUB_RUN_NUMBER))
./gradlew :app:assembleRelease -PmjBankVersionCode="$version_code"

bundle=app/build/release-bundle
mkdir -p "$bundle"
cp app/build/outputs/apk/release/app-release.apk "$bundle/MJBank.apk"
python3 scripts/release.py prepare "$bundle" "$version_name" "$version_code"
scripts/verify-release.sh "$bundle"
