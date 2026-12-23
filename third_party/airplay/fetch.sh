#!/usr/bin/env bash
# Fetches the receiver's native sources at the commits upstream (jqssun/android-airplay-server,
# see UPSTREAM) pins as submodules, and applies upstream's UxPlay patches. Runs before CMake;
# does nothing once everything is in place.
set -euo pipefail
cd "$(dirname "$0")/src/main/cpp"
mkdir -p third_party
get() { # dir url commit
  local dir="third_party/$1"
  if [ -f "$dir/.neon-fetched" ] && [ "$(cat "$dir/.neon-fetched")" = "$3" ]; then return; fi
  rm -rf "$dir"; mkdir -p "$dir"
  git -C "$dir" init -q
  git -C "$dir" remote add origin "$2"
  local i
  for i in 1 2 3 4; do
    git -C "$dir" fetch -q --depth 1 origin "$3" && break
    echo "fetch of $1 failed, try $i" >&2; sleep $((i * 5))
  done
  git -C "$dir" checkout -q FETCH_HEAD
  echo "$3" > "$dir/.neon-fetched"
  [ "$1" = UxPlay ] && rm -f "$dir/.neon-patched"
  return 0
}
get UxPlay https://github.com/FDH2/UxPlay.git df67c212a433cf6dda3676dd40c097900d24e645
get libplist https://github.com/libimobiledevice/libplist.git f41b1ea67045e0c09339974d83e389972d84f166
get openssl-cmake https://github.com/viaduck/openssl-cmake.git 4edd36a8dab5f85a8f92650b5bdf6e0cab13aab8
get ffmpeg https://github.com/FFmpeg/FFmpeg.git 38b88335f99e76ed89ff3c93f877fdefce736c13
if [ ! -f third_party/UxPlay/.neon-patched ]; then
  for p in $(ls patches/UxPlay/*.patch | sort); do
    git -C third_party/UxPlay apply --unidiff-zero "$PWD/$p"
  done
  touch third_party/UxPlay/.neon-patched
fi
echo "AirPlay sources ready"
