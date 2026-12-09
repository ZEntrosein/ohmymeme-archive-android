#!/usr/bin/env bash
# Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
set -euo pipefail
apk=${1:?Pass the release APK path}
repo_root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
build_tools="${ANDROID_HOME:-${ANDROID_SDK_ROOT:?Android SDK is required}}/build-tools/36.0.0"
expected=$(tr -d '[:space:]' < "$repo_root/keystore/release-certificate.sha256")
report=$("$build_tools/apksigner" verify --verbose --print-certs "$apk")
actual=$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' <<< "$report" | tr '[:upper:]' '[:lower:]')
signers=$(grep -c '^Signer #[0-9][0-9]* certificate SHA-256 digest:' <<< "$report")
test "$signers" -eq 1
if [ "$actual" != "$expected" ]; then
  echo 'APK signer does not match the permanent repository certificate. Refusing distribution.' >&2
  exit 1
fi
badging=$("$build_tools/aapt" dump badging "$apk")
grep "^package: name='com.zentrosein.ohmymeme.archive'" <<< "$badging"
if grep -q '^application-debuggable' <<< "$badging"; then
  echo 'The installable channel must contain a Release APK.' >&2
  exit 1
fi
printf 'Permanent signing certificate SHA-256: %s\n' "$actual"
