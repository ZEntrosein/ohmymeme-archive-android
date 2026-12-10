#!/usr/bin/env bash
# Only run on the disposable CI emulator; never uninstall anything on a physical phone.
# Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
set -euo pipefail
test "$(adb -e shell getprop ro.kernel.qemu | tr -d '\r')" = '1'
package=com.zentrosein.ohmymeme.archive
shopt -s nullglob
apks=(app/build/stable-apk/OhMyMeme-Archive-Android-*-release.apk)
test "${#apks[@]}" -eq 1
bash scripts/verify-release-apk.sh "${apks[0]}"
if adb -e shell pm path "$package" | grep -q '^package:'; then adb -e uninstall "$package"; fi
adb -e install "${apks[0]}"
adb -e root
adb -e wait-for-device
test "$(adb -e shell id -u | tr -d '\r')" = '0'
adb -e shell "mkdir -p /data/user/0/$package/files"
adb -e shell "printf 'archive-upgrade-preserved' > /data/user/0/$package/files/upgrade-probe.txt"
app_uid=$(adb -e shell stat -c '%u' "/data/user/0/$package" | tr -d '\r')
adb -e shell "chown $app_uid:$app_uid /data/user/0/$package/files /data/user/0/$package/files/upgrade-probe.txt"
adb -e install -r "${apks[0]}"
test "$(adb -e shell "cat /data/user/0/$package/files/upgrade-probe.txt" | tr -d '\r')" = 'archive-upgrade-preserved'
echo 'Fixed-signature reinstall succeeded and preserved the existing app data marker.'
adb -e unroot
adb -e wait-for-device
adb -e logcat -b crash -c
adb -e shell am start -W -n "$package/com.ohmymeme.app.MainActivity"
sleep 3
if ! adb -e shell pidof "$package" | grep -q '[0-9]'; then
  adb -e logcat -b crash -d
  echo 'Release cold startup failed.' >&2
  exit 1
fi
echo 'Release cold startup succeeded.'
adb -e shell am force-stop "$package"
adb -e uninstall "$package"
