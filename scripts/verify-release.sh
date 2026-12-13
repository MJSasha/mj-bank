#!/usr/bin/env bash
set -euo pipefail

export MJ_BANK_CERT_SHA256="${MJ_BANK_CERT_SHA256:-$(cat scripts/release-cert.sha256)}"
directory="${1:?Path to release bundle}"
tools="${ANDROID_HOME:?Android SDK}/build-tools/36.0.0"
"$tools/apksigner" verify --print-certs "$directory/MJBank.apk" > "$directory/certs.tmp"
"$tools/aapt" dump badging "$directory/MJBank.apk" > "$directory/badging.tmp"
trap 'rm -f "$directory"/{certs,badging}.tmp' EXIT
python3 scripts/release.py verify "$directory"
