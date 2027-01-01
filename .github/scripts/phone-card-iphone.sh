#!/bin/bash
# The iPhone app in the simulator, against the stand-in box on this Mac (phone/ios/UITests).
set -uo pipefail
cd "$(dirname "$0")/../.."
mkdir -p shots /tmp/neon-shots
python3 "$([ -d phone/tmpweb ] && echo phone/tmpweb || echo web)/test/remote-mock.py" 8231 os & MOCK=$!
trap 'kill $MOCK 2>/dev/null' EXIT
UDID=$(xcrun simctl list devices available -j | python3 -c "
import json,sys
f=[(r,d['name'],d['udid']) for r,ds in json.load(sys.stdin)['devices'].items() for d in ds if 'iOS' in r and d['name'].startswith('iPhone') and 'Pro' in d['name'] and 'Max' not in d['name']]
f.sort(); print(f[-1][2], file=sys.stdout); print(f[-1], file=sys.stderr)")
xcrun simctl boot "$UDID"; xcrun simctl bootstatus "$UDID" -b >/dev/null
xcrun simctl ui "$UDID" appearance dark
xcrun simctl status_bar "$UDID" override --time 21:41 --batteryState charged --batteryLevel 100 --wifiBars 3
cd phone/ios
xcodebuild test -project NeonRemote.xcodeproj -scheme NeonRemote -sdk iphonesimulator -destination "id=$UDID" -derivedDataPath build/sim \
  CODE_SIGN_IDENTITY="-" CODE_SIGNING_REQUIRED=NO CODE_SIGNING_ALLOWED=YES ONLY_ACTIVE_ARCH=YES > ../../shots/iphone-test.log 2>&1
rc=$?
cd ../..
cp /tmp/neon-shots/*.png shots/ 2>/dev/null
xcrun simctl spawn "$UDID" log show --info --debug --last 8m --predicate 'subsystem == "com.neontokyo.remote"' --style compact > shots/iphone-app.log 2>/dev/null
grep -E "TIMED|error:|Assertion|failed|passed|Test Case" shots/iphone-test.log | sort -u | head -40
tail -60 shots/iphone-app.log | cut -c1-200
tail -c 200000 shots/iphone-test.log > shots/t && mv shots/t shots/iphone-test.log
for f in shots/iphone-*.png; do sips -Z 1700 "$f" >/dev/null 2>&1; done
exit $rc
