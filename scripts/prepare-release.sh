#!/usr/bin/env bash
set -euo pipefail

: "${GITHUB_RUN_NUMBER:?Run in the Android workflow}"
: "${ANDROID_HOME:?Android SDK is required}"
mode="${1:-}"
case "$mode" in
  "") : "${MJ_BANK_SIGNING:?Configure the signing environment}" ;;
  --dry-run) ;;
  *) echo "Unknown mode: $mode" >&2; exit 1 ;;
esac

umask 077
signing_input="${MJ_BANK_SIGNING:-}"
unset MJ_BANK_SIGNING MJ_BANK_KEYSTORE MJ_BANK_STORE_PASSWORD MJ_BANK_KEY_PASSWORD MJ_BANK_KEY_ALIAS
version_name="$(sed -n 's/^mjBankVersionName=//p' gradle.properties)"
version_code=$((1000 + GITHUB_RUN_NUMBER))
./gradlew :app:assembleRelease --build-cache --no-daemon "-PmjBankVersionCode=$version_code"

signing_dir="$(mktemp -d)"
trap 'rm -rf "$signing_dir"' EXIT
store="$signing_dir/release.p12"
alias=mjbank-release

if [[ "$mode" == '--dry-run' ]]; then
  MJ_BANK_APK_PASSWORD="$(openssl rand -hex 24)"
  export MJ_BANK_APK_PASSWORD
  keytool -genkeypair -storetype PKCS12 -keystore "$store" -storepass:env MJ_BANK_APK_PASSWORD \
    -keypass:env MJ_BANK_APK_PASSWORD -alias "$alias" -keyalg RSA -keysize 2048 -validity 1 \
    -dname 'CN=MJ Bank CI dry run' >/dev/null 2>&1
  MJ_BANK_CERT_SHA256="$(keytool -exportcert -keystore "$store" -storepass:env MJ_BANK_APK_PASSWORD -alias "$alias" |
    shasum -a 256 | cut -d' ' -f1)"
  export MJ_BANK_CERT_SHA256
else
  MJ_BANK_APK_PASSWORD="$(jq -er '.password | strings | select(length > 0)' <<< "$signing_input")"
  export MJ_BANK_APK_PASSWORD
  if [[ "${GITHUB_ACTIONS:-}" == true ]]; then
    masked_password="${MJ_BANK_APK_PASSWORD//%/%25}"
    masked_password="${masked_password//$'\r'/%0D}"
    printf '::add-mask::%s\n' "${masked_password//$'\n'/%0A}"
    unset masked_password
  fi
  jq -er '.keystore | strings | select(length > 0)' <<< "$signing_input" | base64 --decode > "$store"
fi
unset signing_input

bundle=app/build/release-bundle
mkdir -p "$bundle"
"$ANDROID_HOME/build-tools/36.0.0/apksigner" sign --ks "$store" --ks-key-alias "$alias" \
  --ks-pass env:MJ_BANK_APK_PASSWORD --key-pass env:MJ_BANK_APK_PASSWORD --v4-signing-enabled false \
  --out "$bundle/MJBank.apk" app/build/outputs/apk/release/app-release-unsigned.apk
unset MJ_BANK_APK_PASSWORD
python3 scripts/release.py prepare "$bundle" "$version_name" "$version_code"
scripts/verify-release.sh "$bundle"
