#!/usr/bin/env bash
# Unpacks a Ugoos SK3 firmware archive and writes a text-only inventory (no Ugoos binaries
# leave the runner). Usage: inventory.sh <firmware archive or update.img> <workdir> <out.md>
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
src="$1"; work="$2"; out="$3"
mkdir -p "$work"
: > "$out"
say() { printf '%s\n' "$*" >> "$out"; }
block() { say '```'; cat >> "$out"; say '```'; say ''; }

say "# Ugoos SK3 firmware inventory"
say ""
say "Source file: \`$(basename "$src")\`, $(stat -c %s "$src") bytes, sha256 \`$(sha256sum "$src" | cut -c1-64)\`"
say ""

# 1. Archive -> update.img
img="$src"
if ! head -c 4 "$src" | grep -q 'RKFW\|RKAF'; then
  mkdir -p "$work/archive"
  7z x -y -o"$work/archive" "$src" > /dev/null || true
  say "## Archive contents"
  (cd "$work/archive" && find . -type f -printf '%10s  %p\n' | sort -k2) | block
  img="$(find "$work/archive" -type f -size +100M -print0 | xargs -0 ls -S | head -1)"
fi
[ -f "$img" ] || { say "No update.img found."; exit 0; }
say "update.img: \`$(basename "$img")\`, sha256 \`$(sha256sum "$img" | cut -c1-64)\`"
say ""

# 2. RKFW/RKAF parts
say "## Package parts (RKAF)"
python3 -I "$here/rkfw.py" "$img" "$work/parts" | block
rm -f "$img"   # free disk; parts are on disk now
parts="$work/parts"
if [ -f "$parts/parameter.txt" ]; then
  say "## parameter.txt (partition layout and boot cmdline)"
  block < "$parts/parameter.txt"
fi
say "## Images in the package"
(cd "$parts" && for f in *; do
  m=$(head -c 8 "$f" | od -An -tx1 | tr -d ' \n')
  printf '%-28s %12s  magic %s\n' "$f" "$(stat -c %s "$f")" "$m"
done) | block

# 3. Boot images: cmdline / selinux
say "## Kernel cmdline hints (boot, vendor_boot)"
for b in boot.img vendor_boot.img boot_a.img; do
  [ -f "$parts/$b" ] || continue
  echo "--- $b"
  head -c 2097152 "$parts/$b" | strings -n 12 | grep -E 'androidboot|selinux|console=|earlycon' | head -20
done | block

# 4. Boot logos
for r in resource.img; do
  [ -f "$parts/$r" ] || continue
  say "## resource.img (boot logos, device trees)"
  python3 -I "$here/rsce.py" "$parts/$r" | block
done

# 5. super.img -> logical partitions
super="$parts/super.img"
if [ -f "$super" ]; then
  if [ "$(head -c 4 "$super" | od -An -tx1 | tr -d ' ')" = "3aff26ed" ]; then
    simg2img "$super" "$work/super.raw" && rm -f "$super" && super="$work/super.raw"
  fi
  say "## super.img logical partitions"
  python3 -I "$here/lpunpack.py" "$super" | block
  python3 -I "$here/lpunpack.py" "$super" "$work/lp" > /dev/null
  rm -f "$super"
fi

# 6. Filesystems -> extract (ext4 via debugfs, erofs via fsck.erofs)
mkdir -p "$work/fs"
for i in "$work"/lp/*.img "$parts"/system*.img "$parts"/product*.img "$parts"/vendor*.img "$parts"/odm*.img; do
  [ -f "$i" ] || continue
  n="$(basename "$i" .img)"; d="$work/fs/$n"
  [ -d "$d" ] && continue
  sz=$(stat -c %s "$i"); [ "$sz" -gt 0 ] || continue
  mkdir -p "$d"
  if [ "$(dd if="$i" bs=1 skip=1024 count=4 2>/dev/null | od -An -tx1 | tr -d ' ')" = "e2e1f5e0" ]; then
    fsck.erofs --extract="$d" "$i" > /dev/null 2>&1 && echo "$n erofs" >> "$work/fstypes"
  elif [ "$(dd if="$i" bs=1 skip=1080 count=2 2>/dev/null | od -An -tx1 | tr -d ' ')" = "53ef" ]; then
    debugfs -R "rdump / $d" "$i" > /dev/null 2>&1 && echo "$n ext4" >> "$work/fstypes"
  else
    echo "$n unknown" >> "$work/fstypes"
  fi
done
say "## Filesystem types"
block < "$work/fstypes"

# 7. Build props
say "## Build properties"
for p in $(find "$work/fs" -name build.prop -o -name default.prop | sort); do
  echo "--- ${p#$work/fs/}"
  grep -E '^(ro\.(build\.(tags|type|fingerprint|version\.(release|sdk|security_patch|incremental)|display\.id|id|flavor)|product\.(model|name|device|brand|manufacturer)|sf\.lcd_density|surface_flinger\.[a-z_]+|hwui\.[a-z_]+|debuggable|secure|adb\.secure|boot\.[a-z_]+|com\.google\.[a-z_.]+|dolby[a-z_.]*|vendor\.[a-z_.]*(afr|hdr|dv|dolby|memc)[a-z_.]*|config\.[a-z_]+)|persist\.[a-z_.]*(adb|afr|hdr|dv|dolby|memc|timezone|ugoos|framebuffer|resolution|density)[a-z_.]*|(ro|persist)\.sys\.[a-z_.]*(timezone|density|resolution|ui|hdmi|afr)[a-z_.]*)=' "$p" | sort
done | block

# 8. Apps
say "## Apps (partition, folder, package, label, version, size)"
aapt="$(ls -d "${ANDROID_HOME:-/usr/local/lib/android/sdk}"/build-tools/*/aapt 2>/dev/null | sort -V | tail -1)"
find "$work/fs" -name '*.apk' | sort | while read -r a; do
  rel="${a#$work/fs/}"
  info=""
  if [ -n "$aapt" ]; then
    info="$("$aapt" dump badging "$a" 2>/dev/null | awk -F"'" '/^package:/{p=$2; v=$6} /^application-label:/{l=$2} END{printf "%s | %s | %s", p, l, v}')"
  fi
  printf '%s | %s | %s KB\n' "$rel" "$info" "$(( $(stat -c %s "$a") / 1024 ))"
done | block

say "## Privileged permission whitelists"
find "$work/fs" -path '*etc/permissions/*' -name '*.xml' | xargs grep -l 'privapp-permissions' 2>/dev/null | sed "s#$work/fs/##" | sort | block

say "## Default home / launcher candidates (HOME intent in manifests via aapt)"
if [ -n "$aapt" ]; then
  find "$work/fs" -name '*.apk' | while read -r a; do
    if "$aapt" dump xmltree "$a" AndroidManifest.xml 2>/dev/null | grep -q 'android.intent.category.HOME'; then
      echo "${a#$work/fs/}"
    fi
  done | sort
fi | block

# 9. Signing: framework-res certificate vs AOSP test key
say "## Platform signing key"
fr="$(find "$work/fs" -name framework-res.apk | head -1)"
if [ -n "$fr" ]; then
  keytool -printcert -jarfile "$fr" 2>/dev/null | grep -E 'Owner|Issuer|SHA256' > "$work/fr-cert.txt" || true
  if [ -n "${AOSP_PLATFORM_PEM:-}" ] && [ -f "$AOSP_PLATFORM_PEM" ]; then
    aosp="$(keytool -printcert -file "$AOSP_PLATFORM_PEM" 2>/dev/null | grep SHA256 | head -1 | awk '{print $2}')"
    echo "AOSP platform test key SHA256: $aosp" >> "$work/fr-cert.txt"
    ours="$(grep -m1 SHA256 "$work/fr-cert.txt" | awk '{print $2}')"
    if [ -n "$aosp" ] && [ "$ours" = "$aosp" ]; then echo "RESULT: framework is signed with the PUBLIC AOSP test key" >> "$work/fr-cert.txt"
    else echo "RESULT: framework uses a private platform key (not AOSP test key)" >> "$work/fr-cert.txt"; fi
  fi
  block < "$work/fr-cert.txt"
else
  say "framework-res.apk not found"; say ""
fi

# 10. Boot animation, init services, autostart suspects
say "## Boot animation files"
find "$work/fs" -iname 'bootanimation*' -o -iname 'shutdownanimation*' | sed "s#$work/fs/##" | sort | block
say "## Vendor init services (names only)"
find "$work/fs" -name '*.rc' -path '*init*' | xargs grep -hE '^service ' 2>/dev/null | awk '{print $2, $3}' | sort -u | block
say "## SELinux policy hints"
find "$work/fs" -name 'plat_sepolicy_vers.txt' -o -name 'selinux_version' -o -name 'vendor_sepolicy.cil' -o -name 'precompiled_sepolicy' | sed "s#$work/fs/##" | block
say "## Overlays (RRO)"
find "$work/fs" -path '*overlay*' -name '*.apk' | sed "s#$work/fs/##" | sort | block
say "## su / Magisk traces"
find "$work/fs" \( -name 'su' -o -iname '*magisk*' \) | sed "s#$work/fs/##" | block

# 11. Picture settings: what the box's own settings can change and where they are stored
# (key names, property names and sysfs paths only, read out of the code as text)
say "## Picture settings: apps that handle display / HDR / colour"
pic="$work/pic"; mkdir -p "$pic"
find "$work/fs" \( -name '*.apk' -o -name '*.jar' \) | sort | while read -r a; do
  : > "$pic/one"
  for dex in $(unzip -Z1 "$a" 2>/dev/null | grep -E '^classes[0-9]*\.dex$'); do
    unzip -p "$a" "$dex" 2>/dev/null | strings -n 6 >> "$pic/one"
  done
  if grep -qiE 'colordepth|color_depth|colorformat|color_mode|hdr_mode|hdrmode|dolby.?vision|RkDisplayOutput|baseparameter|DisplayOutputManager|frame_rate_match|afr_' "$pic/one"; then
    echo "${a#$work/fs/}"
    grep -E '^(persist|ro|sys|vendor)\.[A-Za-z0-9_.]{4,}$' "$pic/one" | grep -iE 'hdmi|hdr|dv|dolby|color|colour|depth|resolution|display|afr|frame|memc|sr_|super|hdcp|cec|bt2020|range|ycbcr|yuv|rgb|tone|mode' | sed "s#^#  prop  #" >> "$pic/props"
    grep -E '^/sys/[A-Za-z0-9_./-]{4,}$' "$pic/one" | sed "s#^#  sysfs #" >> "$pic/sysfs"
    grep -E '^[a-z][a-z0-9_]{4,48}$' "$pic/one" | grep -iE 'hdr|dolby|dv_|color|colour|depth|resolution|afr|frame_rate|memc|super_res|hdcp|range|ycbcr|yuv|rgb|tone|deep|match_content|refresh' | sed "s#^#  key   #" >> "$pic/keys"
    grep -E '(RGB|YCBCR|YUV|YCbCr)[A-Za-z0-9_-]*[0-9]|[0-9]+ ?[Bb]it|(4:4:4|4:2:2|4:2:0)' "$pic/one" | grep -vE '\s{2,}' | head -60 | sed "s#^#  value #" >> "$pic/values"
  fi
done | block
say "## Picture settings: system properties named in that code"
sort -u "$pic/props" 2>/dev/null | head -300 | block
say "## Picture settings: sysfs paths named in that code"
sort -u "$pic/sysfs" 2>/dev/null | head -200 | block
say "## Picture settings: settings keys named in that code"
sort -u "$pic/keys" 2>/dev/null | head -300 | block
say "## Picture settings: colour format values named in that code"
sort -u "$pic/values" 2>/dev/null | head -150 | block
say "## Picture settings: native libraries and init (properties they read)"
find "$work/fs" \( -path '*/lib64/*' -o -path '*/bin/*' -o -path '*/bin/hw/*' \) -type f 2>/dev/null \
  | grep -iE 'hwc|hwcomposer|display|baseparam|hdmi|drm|composer|afr|dolby|dovi' | while read -r b; do
    echo "--- ${b#$work/fs/}"
    strings -n 8 "$b" 2>/dev/null | grep -E '^(persist|vendor|sys|ro)\.[A-Za-z0-9_.]+$' | grep -iE 'hdmi|hdr|dv|dolby|color|depth|resolution|display|afr|frame|memc|hdcp|bt2020|range|ycbcr|yuv|rgb|tone|mode|vop|hwc' | sort -u | head -80
  done | block
find "$work/fs" -name '*.rc' | xargs grep -hE 'property:(persist|vendor|sys)\.[a-z_.]*(hdmi|hdr|color|resolution|afr|dolby|dv|memc|display)' 2>/dev/null | sort -u | head -80 | block

# 12. How the box's own settings change the picture: method and class names in the display code,
# and the words its settings screens show (names only)
say "## Picture settings: display API (class and method names)"
for a in $(find "$work/fs" \( -name 'framework.jar' -o -name 'services.jar' -o -name 'TvSettings.apk' -o -name 'Settings.apk' -o -name 'AfrService.apk' \) | sort); do
  echo "--- ${a#$work/fs/}"
  for dex in $(unzip -Z1 "$a" 2>/dev/null | grep -E '^classes[0-9]*\.dex$'); do unzip -p "$a" "$dex" 2>/dev/null | strings -n 5; done \
    | grep -E '^L[a-z].*(Rk|rockchip|Rockchip|DisplayOutput|OutputManager|Hdmi|Dovi|Dolby|Hdr|DisplaySetting|ColorMode|DisplayDevice)[A-Za-z0-9_/$]*;$|^(set|get|save|update|is|has|switch)[A-Za-z0-9]*(Color|Hdr|HDR|Depth|Format|Resolution|Dovi|Dolby|Dv|DV|Hdmi|HDMI|Mode|Range|Space|Memc|Afr|Svep|Sr|BCSH|Bcsh|Overscan)[A-Za-z0-9]*$' \
    | grep -E 'Rk|rockchip|Rockchip|Output|Hdmi|HDMI|Dovi|Dolby|Hdr|HDR|Bcsh|BCSH|Depth|ColorMode|Color(Format|Space|Range)|Memc|MEMC|Svep|Afr|Resolution|Overscan|Modelist|CorlorMode' \
    | sort -u | head -220
done | block
say "## Picture settings: words on the box's settings screens"
if [ -n "$aapt" ]; then
  for a in $(find "$work/fs" \( -name 'TvSettings.apk' -o -name 'AfrService.apk' \) | sort); do
    echo "--- ${a#$work/fs/}"
    "$aapt" dump strings "$a" 2>/dev/null | sed -E 's/^String #[0-9]+: //' \
      | grep -iE 'hdr|dolby|vision|colou?r (format|space|depth|mode|range)|ycbcr|rgb|bit|4:4:4|4:2:2|4:2:0|resolution|refresh|frame rate|afr|memc|super.?res|svep|motion|tone|llDV|player.?led|tv.?led|hdcp|overscan|screen scale|bcsh|brightness|contrast|saturation|hue' \
      | grep -P '^[\x20-\x7E]+$' | grep -viE 'bluetooth|per sample|bit rate|kbit|mbit|speech|forget|disk' \
      | awk 'length($0) < 120' | sort -u | head -260
  done | block
fi

# 13. Screen sharing from phones: the firmware's own Miracast receiver (com.rockchip.wfd) and DLNA
# renderer, as text: what their manifests declare (activities, services, actions, permissions)
# and the class and method names in their code, so Neon Tokyo OS can drive them from its own
# screen-sharing mode (names only)
say "## Screen sharing: the firmware's Miracast and DLNA apps"
for a in $(find "$work/fs" \( -name 'WifiDisplay.apk' -o -name 'DLNA.apk' \) | sort); do
  echo "--- ${a#$work/fs/}"
  if [ -n "$aapt" ]; then
    "$aapt" dump xmltree "$a" AndroidManifest.xml 2>/dev/null \
      | grep -E 'E: (activity|service|receiver|provider|action|category|uses-permission|permission|data|application)|A: android:(name|exported|permission|scheme|process|sharedUserId|persistent)' \
      | sed -E 's/\(0x[0-9a-f]+\)//g; s/ \(Raw: [^)]*\)//' | head -160
  fi
  echo "-- code"
  for dex in $(unzip -Z1 "$a" 2>/dev/null | grep -E '^classes[0-9]*\.dex$'); do unzip -p "$a" "$dex" 2>/dev/null | strings -n 5; done \
    | grep -E '^Lcom/rockchip[A-Za-z0-9_/$]*;$|^Lcom/rockchips[A-Za-z0-9_/$]*;$|^(start|stop|set|get|on|enable|disable|connect)[A-Za-z0-9]*(Wfd|Wifi|Display|Sink|Source|Rtsp|P2p|Peer|Group|Session|Render|Miracast)[A-Za-z0-9]*$|wfd|WFD|rtsp|Miracast|miracast|p2p0|7236' \
    | awk 'length($0) < 140' | sort -u | head -160
done | block
say "## Screen sharing: Wi-Fi Display in the framework and native parts"
{
  find "$work/fs" \( -iname '*wfd*' -o -iname '*miracast*' -o -iname '*wifidisplay*' -o -iname '*rtsp*' \) | sed "s#$work/fs/##" | sort | head -60
  grep -rhoE 'config_enableWifiDisplay[^<]*<[^>]*>[a-z]*' "$work/fs" 2>/dev/null | head -5
  find "$work/fs" -name 'wpa_supplicant*.conf' -o -name 'p2p_supplicant*.conf' | while read -r f; do echo "${f#$work/fs/}:"; grep -E '^(wfd|p2p|device_name|device_type|config_methods)' "$f" | head -10; done
} | block

df -h "$work" | tail -1 | sed 's/^/disk after: /' >> "$out"
