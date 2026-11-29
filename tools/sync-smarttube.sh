#!/usr/bin/env bash
# Copies the latest SmartTube engine (MediaServiceCore + SharedModules) into third_party/smarttube
# and re-applies Neon Tokyo's small changes. Prints "changed" or "unchanged" as its last line.
set -euo pipefail
cd "$(dirname "$0")/.."
T=third_party/smarttube
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

git clone -q --depth 1 https://github.com/yuliskov/MediaServiceCore "$WORK/msc"
git clone -q --depth 1 https://github.com/yuliskov/SharedModules "$WORK/shared"
MSC=$(git -C "$WORK/msc" rev-parse HEAD)
SHARED=$(git -C "$WORK/shared" rev-parse HEAD)

copy() { # from to
  # keep our manifest, replace the rest
  local keep="$WORK/manifest.xml"
  cp "$2/AndroidManifest.xml" "$keep"
  rm -rf "$2"
  mkdir -p "$2"
  cp -r "$1/." "$2/"
  cp "$keep" "$2/AndroidManifest.xml"
}
copy "$WORK/msc/youtubeapi/src/main" "$T/youtubeapi/src/main"
copy "$WORK/msc/mediaserviceinterfaces/src/main" "$T/mediaserviceinterfaces/src/main"
copy "$WORK/shared/sharedutils/src/main" "$T/sharedutils/src/main"
copy "$WORK/shared/commons-io-2.8.0/src/main" "$T/commons-io/src/main"

# OkHttpProfiler is a debug tool we don't ship
P="$T/sharedutils/src/main/java/com/liskovsoft/sharedutils/okhttp/OkHttpCommons.java"
sed -i '/import com.localebro.okhttpprofiler.OkHttpProfilerInterceptor;/d' "$P"
sed -i 's|okBuilder.addInterceptor(new OkHttpProfilerInterceptor());|// Neon Tokyo: OkHttpProfiler left out (debug-only tool)|' "$P"

# OkHttp 4 marks the engine's OkHttp 3 calls as errors for Kotlin; let them through
python3 tools/smarttube-okhttp4.py "$T"

printf 'MediaServiceCore %s\nSharedModules %s\n' "$MSC" "$SHARED" > "$T/UPSTREAM"

if git diff --quiet -- "$T" && [ -z "$(git ls-files --others --exclude-standard -- "$T")" ]; then
  echo unchanged
else
  echo changed
fi
