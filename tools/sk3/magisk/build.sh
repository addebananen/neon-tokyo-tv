#!/usr/bin/env bash
# Builds the Neon Tokyo OS Magisk module zip.
# Usage: build.sh <neon-tokyo.apk> <version name> <version code> <out.zip> [boot-1080.zip boot-2160.zip]
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
apk="$(realpath "$1")"; ver="$2"; code="$3"; out="$(realpath -m "$4")"; boot1080="${5:+$(realpath "$5")}"; boot2160="${6:+$(realpath "$6")}"
stage="$(mktemp -d)"
cp -r "$here/module/." "$stage/"
sed -i "s/@VERSION@/$ver/; s/@VERSIONCODE@/$code/" "$stage/module.prop"

# Neon as a privileged system app; the in-app updater keeps updating it as an "updated system app"
mkdir -p "$stage/system/priv-app/NeonTokyoOS"
cp "$apk" "$stage/system/priv-app/NeonTokyoOS/NeonTokyoOS.apk"
# Android does not unpack native libraries of apps on /system: they sit beside the APK (the Rust
# Siri engine, the subtitle renderer, the decoders' helpers)
libs="$(mktemp -d)"
unzip -q -o "$apk" 'lib/arm64-v8a/*' -d "$libs" 2>/dev/null || true
if [ -d "$libs/lib/arm64-v8a" ]; then
  mkdir -p "$stage/system/priv-app/NeonTokyoOS/lib/arm64"
  cp "$libs"/lib/arm64-v8a/*.so "$stage/system/priv-app/NeonTokyoOS/lib/arm64/"
  echo "native libs: $(ls "$stage/system/priv-app/NeonTokyoOS/lib/arm64" | tr '\n' ' ')"
fi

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
} > "$stage/system/etc/permissions/privapp-permissions-neontokyo-os.xml"

# Both sizes ride along; customize.sh keeps the one that matches the box's framebuffer
if [ -n "$boot1080" ]; then
  mkdir -p "$stage/bootanim"
  cp "$boot1080" "$stage/bootanim/1080.zip"
  [ -n "$boot2160" ] && cp "$boot2160" "$stage/bootanim/2160.zip"
fi
rm -f "$out"
(cd "$stage" && zip -qr9 "$out" . -x '*.DS_Store')
echo "$out: $(stat -c %s "$out") bytes, package $pkg"
