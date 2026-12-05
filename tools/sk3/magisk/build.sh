#!/usr/bin/env bash
# Builds the Neon Tokyo OS Magisk module zip.
# Usage: build.sh <neon-tokyo.apk> <version name> <version code> <out.zip> [bootanimation.zip]
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
apk="$(realpath "$1")"; ver="$2"; code="$3"; out="$(realpath -m "$4")"; boot="${5:+$(realpath "$5")}"
stage="$(mktemp -d)"
cp -r "$here/module/." "$stage/"
sed -i "s/@VERSION@/$ver/; s/@VERSIONCODE@/$code/" "$stage/module.prop"

# Neon as a privileged system app; the in-app updater keeps updating it as an "updated system app"
mkdir -p "$stage/system/priv-app/NeonTokyo"
cp "$apk" "$stage/system/priv-app/NeonTokyo/NeonTokyo.apk"

# Whitelist every permission the APK asks for. Android 12 enforces this list for priv-apps and
# refuses to boot when a privileged permission is requested but not listed.
aapt="$(ls -d "${ANDROID_HOME:-/usr/local/lib/android/sdk}"/build-tools/*/aapt | sort -V | tail -1)"
pkg="$("$aapt" dump badging "$apk" | awk -F"'" '/^package:/{print $2}')"
mkdir -p "$stage/system/etc/permissions"
{
  echo '<?xml version="1.0" encoding="utf-8"?>'
  echo '<permissions>'
  echo "    <privapp-permissions package=\"$pkg\">"
  "$aapt" dump permissions "$apk" | sed -n "s/^uses-permission: name='\([^']*\)'.*/\1/p" | grep '^android\.permission\.' | sort -u |
    while read -r p; do echo "        <permission name=\"$p\"/>"; done
  echo '    </privapp-permissions>'
  echo '</permissions>'
} > "$stage/system/etc/permissions/privapp-permissions-neontokyo.xml"

if [ -n "$boot" ]; then
  mkdir -p "$stage/system/product/media"
  cp "$boot" "$stage/system/product/media/bootanimation.zip"
fi
rm -f "$out"
(cd "$stage" && zip -qr9 "$out" . -x '*.DS_Store')
echo "$out: $(stat -c %s "$out") bytes, package $pkg"
