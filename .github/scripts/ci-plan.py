#!/usr/bin/env python3
"""What a run of Neon Tokyo OS's or the Google TV app's CI has to do: the files changed since the
branch was last green, and which parts of the walks look at them (Adrian, 2026-12-30: test what
the change touches; the whole set later, when polishing or hunting bugs).

  ci-plan.py os|tv   reads the run from the environment (EVENT, BRANCH, SHA, MSG, IN_*, GITHUB_*)
                     and writes the plan to GITHUB_OUTPUT and the run's summary
  ci-plan.py smoke   the same for Build APK, the Google TV app's own walk (tv-smoke.sh) and its release
  ci-plan.py show <base> [head]   prints the plan for a local range of commits

The head commit's message may say more (the last word on a kind of part wins):
  [os-ci full]                    every part, the health pass and the module
  [os-ci build]                   the build and the unit tests alone, no emulator (the next run without
                                  a tag looks at what this one left out)
  [os-ci 4k:a,h motion:none]      these parts; a kind left out is chosen from the change
  [os-ci +4k:h +motion:b2]        these too, beside what the change asks for
  [os-ci health:yes module:yes]   the health pass, the Magisk module (with its boot test)
  [os-ci release:yes]             publish it as a version the box can go back to (os-v...); the OS
                                  branch does so by itself once a day, release:no leaves it out
The Google TV app's tag is [tv-ci ...] with shots:, motion: and health:.
"""
import fnmatch
import hashlib
import json
import os
import re
import subprocess
import sys
import urllib.request

J = "app/src/main/java/com/lumera/app/"
# What each part of the walks shows, so a changed file can name its parts. First match wins.
# k = stills (os-4k.sh), m = motion clips (os-motion.sh)
RULES = [
    # how a press is answered, and what is read ahead of it
    ([J + "os/OsPress*", J + "os/OsAnswer*", J + "os/OsAtOnce*", J + "os/OsAhead*", J + "os/OsSteady*", J + "ui/details/TitleAhead*",
      J + "ui/motion/KeyPace*"], "k:a1 m:l"),
    ([J + "os/OsLastWish*", J + "youtube/YtAtOnce*"], "m:c1,c3"),
    # (Back's one step: a film's page after the film)
    ([J + "os/OneBack*"], "m:b1"),
    # the bass mode and Bass Dojo
    (["native/neon-jam/*", J + "jam/*"], "k:j"), ([J + "dojo/*"], "k:j2"),
    # YouTube Music and the party, then YouTube
    ([J + "youtube/ui/YtMusic*", J + "youtube/YtMusic*", J + "youtube/*Party*", J + "youtube/ui/YtParty*",
      J + "youtube/Music*", J + "youtube/YtLyrics*", J + "youtube/YtRecord*", J + "youtube/YtNewMusic*",
      J + "youtube/YtEvening*", J + "youtube/YtSongJoin*", J + "youtube/SongMatch*", J + "youtube/CoverArt*",
      J + "youtube/ArtistPictures*", J + "youtube/ui/YtSongTurn*", J + "youtube/ui/YtQueueUi*",
      J + "youtube/ui/YtTastesRow*", J + "youtube/YtTastes*"], "m:m1"),
    ([J + "youtube/YtStandInAccount*", J + "youtube/YtMoveIn*", J + "youtube/ui/YtMoveInPage*"], "m:m2"),
    ([J + "youtube/ui/YtPlayer*", J + "youtube/ui/YtCaption*", J + "youtube/ui/YtChatBeside*", J + "youtube/ui/YtEndPage*",
      J + "youtube/ui/YtMiniPlayer*", J + "youtube/ui/YtFlight*", J + "youtube/ui/YtWatchMore*", J + "youtube/ui/YtCardMenu*",
      J + "youtube/YtPlayback*", J + "youtube/YtSink*", J + "youtube/YtRates*", J + "youtube/YtAv*", J + "youtube/YtAhead*",
      J + "youtube/YtSeries*", J + "youtube/YtResume*", J + "youtube/LocalResume*"], "m:c1"),
    ([J + "youtube/ui/YtAccount*", J + "youtube/ui/YtSubject*", J + "youtube/ui/YtNight*",
      J + "youtube/ui/YtPlaces*", J + "youtube/ui/YtNaming*", J + "youtube/ui/YtShortsBand*", J + "youtube/YtNight*",
      J + "youtube/YtGuest*", J + "youtube/YtKeep*", J + "youtube/YtLists*", J + "youtube/YtLocalLists*",
      J + "youtube/YtPassed*", J + "youtube/YtSession*", J + "youtube/YtBells*",
      J + "youtube/OwnSearch*", J + "youtube/YtFollows*"], "m:c3,m2"),
    ([J + "youtube/ui/YtLooks*", J + "youtube/YtCast*"], "k:c2"),
    ([J + "youtube/YouTubeActivity.kt", J + "youtube/YtModel.kt", J + "youtube/ui/YtUi.kt", J + "youtube/YtEngine.kt"], "m:c1,c2"),
    ([J + "youtube/*", "third_party/smarttube/*"], "m:c2"),
    # the assistant: its island, the calendar's widget, its page in Settings, its ears and voice
    ([J + "assist/*", "app/src/os/java/com/lumera/app/assist/*", "app/src/os/assets/assist/*", "app/src/tv/java/com/lumera/app/assist/*", J + "launcher/BoardAgenda*", J + "launcher/OsVoice*",
      ".github/scripts/os-4k-v.sh", ".github/scripts/voice-fixture.pcm"], "k:v"),
    # live TV
    ([J + "livetv/*", "native/neon-jni/*", J + "fast/*"], "m:b2"),
    # the film player
    ([J + "ui/player/*", J + "data/player/*", J + "data/subtitle/*", J + "data/trailer/*", J + "os/DecoderManager.kt",
      J + "os/HdmiModeOwner.kt", J + "os/DisplayPrefs.kt", J + "os/OsPlayerPreview.kt", J + "os/OsCreditsScenes.kt",
      J + "domain/episode/*"], "m:b3"),
    ([J + "os/DropResume.kt", J + "MainActivity.kt", J + "ui/watchlist/*"], "m:b4"),
    # the film app's pages, its search and its lists
    ([J + "ui/settings/*", J + "ui/addons/*", J + "tvtune/*", J + "siri/*", J + "projectivy/*", J + "data/update/*"], ""),
    ([J + "ui/*", J + "data/*", J + "domain/*", J + "handoff/*", J + "MainActivity.kt", J + "os/OsMoreText.kt",
      J + "os/OsComingSoon.kt", J + "os/OsServiceApps.kt", J + "os/OsLogoInk.kt", J + "os/WordPool.kt"], "m:b1"),
    # a game opened as a channel, with its own theme
    ([J + "launcher/GameChannel*", J + "launcher/GameTheme*", J + "os/GameTheme*",
      # (a game's own picture and the wall of captures)
      J + "launcher/GamePictures*", J + "launcher/CaptureWall*", J + "launcher/CaptureLight*", J + "launcher/CaptureUse*", J + "os/GameFaces*",
      J + "launcher/CaptureShapes*", J + "launcher/GameScenes*", J + "launcher/GameStreet*", J + "launcher/GameOptions*", J + "os/RetroLeft*", J + "os/RetroPeople*"], "k:g"),
    # games: the tab, the library, the sheets, the controllers
    ([J + "launcher/*Game*", J + "launcher/Pad*", J + "launcher/Pc*", J + "os/Game*",
      J + "os/Retro*", J + "os/Pc*", J + "os/Dolphin*", J + "os/Moonlight*", J + "os/Steam*", J + "os/PackedGames*",
      J + "os/ConsoleFolders*", J + "os/OsGames*", J + "overlay/UsbGames*"], "k:b2"),
    ([J + "overlay/Game*", J + "overlay/ScreenStill*"], "k:c1"),
    # (the viewer of a capture is walked after one is taken over a game)
    ([J + "launcher/HomeCaptures*"], "k:g,c1"),
    # looks: the theme picker, waking, the quiet Home, the screensaver, the welcome
    ([J + "launcher/OsThemes*", J + "launcher/OsMyLooks*", J + "launcher/OsDayPass*", J + "launcher/OsAppLook*", J + "launcher/HomeStyle*",
      J + "launcher/HomeIcons*", J + "launcher/IconRemix*", J + "launcher/NeonAura*", J + "launcher/TileScenes*",
      J + "launcher/HomeBackground*", J + "launcher/PictureStill*", J + "os/OsAppLooks*", J + "launcher/PhotoSpots*"], "k:a2,t1,t4"),
    ([J + "launcher/OsPhotoLooks*", J + "launcher/PhotoEvening*", J + "launcher/LookSign*"], "k:t3"),
    ([J + "album/*", J + "remote_input/Album*", "app/src/main/assets/album*",
      ".github/scripts/os-4k-o.sh", ".github/scripts/album-photos.py"], "k:o"),
    ([J + "launcher/*Wake*", J + "intro/*", J + "launcher/Quiet*", J + "launcher/OwnDays*", J + "launcher/HomeDream*", J + "dream/*",
      J + "os/OsProfilesWake*", J + "os/OsAccess*", J + "os/OsRest*", J + "os/SleepQuiet*",
      J + "os/OsGreeting*", J + "launcher/CinemaLights*"], "k:t2"),
    # the guided start and the box's first
    ([J + "launcher/OsWelcome*", J + "launcher/OsGuide*", J + "launcher/ProfileOwn*"], "k:t5"),
    # going back to an earlier version (the way itself is walked by the versions job, with the module)
    ([J + "os/OsVersions*", J + "os/OsDowngrade*", J + "launcher/OsVersions*"], "k:u"),
    # the OS's Settings
    ([J + "launcher/OsSettings*", J + "launcher/OsRoom*", J + "launcher/OsCat*", J + "os/OsSwitch*", J + "os/OsNote.kt", J + "launcher/OsBackup*", J + "launcher/OsName*", J + "os/OsBackup*",
      J + "launcher/HomeProfiles*", J + "os/OsPrefs*", J + "os/OsShortcuts*", J + "os/OsNet*", J + "launcher/HomeUpdates*"], "k:u"),
    # sharing, the phone, one search, watch match
    ([J + "os/share/*", J + "os/WatchMatch*", J + "launcher/WatchMatch*", J + "launcher/PhoneConnect*", J + "launcher/ScreenShare*",
      J + "os/OneSearch*", J + "os/SentLink*", J + "remote_input/*", J + "os/OsLink*", J + "launcher/OsLink*", J + "os/BridgeTyping*",
      "third_party/airplay/*", "web/remote/*"], "k:c2"),
    # the Control Center, banners, what plays
    ([J + "control/*", J + "overlay/*", J + "os/OsNotices*", J + "os/OsAppNotices*", J + "launcher/NowPlaying*",
      J + "launcher/SoundOutputs*", J + "launcher/NowGuess*", J + "launcher/HomeBluetooth*", J + "launcher/BluetoothHelper*"], "k:c1,h1"),
    ([J + "launcher/AppSwitcher*", J + "launcher/RecentApps*", J + "launcher/AppLeave*", J + "launcher/HomeBackTo*",
      J + "launcher/MusicShelf*", J + "launcher/TopShelf*", J + "launcher/YtShelf*", J + "launcher/HomeExtraApps*"], "k:h m:a"),
    # the widgets on Home
    ([J + "launcher/Board*", J + "launcher/HomeBoard*", J + "launcher/HomeWeek*", J + "launcher/WaterLine*"], "k:a1,h2 m:a"),
    # Home itself (the light on Deep Blue; the picker's own files are above)
    ([J + "launcher/glass/*", "app/src/os/assets/tide/*"], "k:a1,a3"),
    ([J + "launcher/*"], "k:a1 m:a"),
    # blocks every page is drawn with
    ([J + "os/OsDialog*", J + "os/OsFocus*", J + "os/OsScreen*", J + "os/OsLabel*", J + "os/OsKeycap*", J + "os/OsGlow*",
      J + "os/OsHoldHint*", J + "os/OsText*", J + "os/OsLane*", J + "os/OsW*"], "k:a1,u m:b1"),
    ([J + "*"], "k:a1 m:b1"),
    (["app/src/*watch_match*"], "k:c2"), (["app/src/*game_drop*"], "k:b2"),
    # what the whole app is made with
    (["app/build.gradle.kts", "app/proguard*", "build.gradle.kts", "settings.gradle.kts", "gradle*", "gradle/*",
      "app/src/main/AndroidManifest.xml", "app/src/os/*", "app/src/main/res/*", "app/src/main/assets/*", "app/src/tv/*",
      "app/libs/*", "third_party/*"], "k:a1 m:b1"),
    (["native/siri-remote/*"], ""),
    # (the phones' own app: walked on test phones by phone-card.yml)
    (["phone/*"], ""),
    # the walks' own scripts: the part whose lines changed (see walk_parts), these where that can't be told
    ([".github/scripts/os-4k-h.sh"], "k:h"),
    ([".github/scripts/os-4k-g.sh"], "k:g"),
    ([".github/scripts/os-4k-u.sh"], "k:u"), ([".github/scripts/yt-standin.sh", ".github/scripts/yt-serve.py"], "m:c1"),
]
WALKS = {".github/scripts/os-4k.sh": ("k", "a1"), ".github/scripts/os-4k-t.sh": ("k", "t1"), ".github/scripts/os-4k-h.sh": ("k", "h"), ".github/scripts/os-4k-j.sh": ("k", "j"), ".github/scripts/os-motion.sh": ("m", "a")}
# A letter alone means all of its pieces
PIECES = {"k": {"a": ["a1", "a2", "a3"], "b": ["b1", "b2"], "c": ["c1", "c2"], "t": ["t1", "t2", "t3", "t4", "t5"], "h": ["h1", "h2"], "j": ["j1", "j2"]},
          "m": {"b": ["b1", "b2", "b3", "b4"], "c": ["c1", "c2", "c3"], "m": ["m1", "m2"]}}
# (b1 walks what t2 and u walk on the SK3, so the OS's full set leaves it out)
# (l times every press on every screen: with the blocks each button is made of, and in the full set)
FULL = {"os": {"k": "a,b2,c,g,t,u,h,j,o", "m": "a,b,c,l,m"}, "tv": {"k": "a,b,c", "m": "a,b,c,l"}}
# The Google TV app's walks have no sound system, themes, settings or notices parts of their own
# (what those show is in these of its own)
TV_PARTS = {"k": {"a1", "a2", "a3", "b1", "b2", "c1", "c2"}, "m": {"a", "b1", "b2", "b3", "b4", "c1", "c2", "c3", "l"}}
TV_FOR = {"k": {"t1": "a2", "t2": "b1", "t3": "a2", "t4": "a2", "t5": "b1", "u": "b1", "h1": "c1", "h2": "c1"}, "m": {"m1": "c2", "m2": "c3"}}
APK_PATHS = ["app", "native", "third_party", "web/remote", "phone/android", "gradle", "gradle.properties", "build.gradle.kts", "settings.gradle.kts"]
BUILT_BY = "2"  # raise when a workflow builds the APK another way, so that no earlier one is taken


def git(*a):
    return subprocess.run(["git", *a], capture_output=True, text=True, check=True).stdout


def api(path):
    url = f"{os.environ.get('GITHUB_API_URL', 'https://api.github.com')}/repos/{os.environ['GITHUB_REPOSITORY']}/{path}"
    req = urllib.request.Request(url, headers={"Authorization": f"Bearer {os.environ['GITHUB_TOKEN']}",
                                               "Accept": "application/vnd.github+json"})
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.load(r)


def pieces(kind, text):
    """"a,b, t1" -> a, b1, b2, t1"""
    out = []
    for p in re.split(r"[,\s]+", text or ""):
        if p in ("", "none"):
            continue
        if not re.fullmatch(r"[a-z][0-9]?|[0-9]", p):
            print(f"not a part: {p}", file=sys.stderr)
            continue
        out += PIECES.get(kind, {}).get(p, [p])
    return out


def walk_parts(path, base, head):
    """The parts of a walk whose own lines changed: the script's `if want x`/`if piece x` blocks"""
    kind, common = WALKS[path]
    text = git("show", f"{head}:{path}").splitlines()
    at, now = [], None
    for line in text:
        m = re.match(r"(?:if|elif) (?:want|piece) (\w+)", line)
        if m:
            now = m.group(1)
        elif line.startswith("# --- shared"):
            now = None
        at.append(now)
    out = set()
    for h in re.finditer(r"^@@ -\S+ \+(\d+)(?:,(\d+))? @@", git("diff", "-U0", base, head, "--", path), re.M):
        first, count = int(h.group(1)), int(h.group(2) or 1)
        for n in range(first, first + max(count, 1)):
            out.add((at[n - 1] if 0 < n <= len(at) else None) or common)
    return {(kind, p) for q in out for p in PIECES[kind].get(q, [q])}


def changed(base, head):
    """Files the branch changed itself since base: its own commits, and in a merge only what the
    merge had to settle (what came in with it was tested where it was made)"""
    files = set(git("log", "--first-parent", "--no-merges", "--name-only", "--format=", f"{base}..{head}").split("\n"))
    for m in git("log", "--first-parent", "--merges", "--format=%H", f"{base}..{head}").split():
        files |= set(git("diff-tree", "--cc", "--no-commit-id", "--name-only", "-r", m).split("\n"))
    return sorted(f for f in files if f)


def parts_for(files, base, head):
    """({(kind, part)}, why)"""
    parts, why = set(), {}
    for f in files:
        if f in WALKS:
            try:
                got = walk_parts(f, base, head)
            except subprocess.CalledProcessError:
                got = {WALKS[f]}
        else:
            got = set()
            for globs, to in RULES:
                if any(fnmatch.fnmatchcase(f, g) for g in globs):
                    for w in to.split():
                        kind, names = w.split(":")
                        got |= {(kind, p) for p in pieces(kind, names)}
                    break
        for g in got:
            why.setdefault(g, []).append(f)
        parts |= got
    return parts, why


def apk_key(head, edition, quick):
    tree = "\n".join(l for l in git("ls-tree", "-r", head, "--", *APK_PATHS).splitlines()
                     if "\tapp/src/test/" not in l and not l.endswith(".md"))
    return hashlib.sha256(f"{edition} {BUILT_BY}{' quick' if quick else ''}\n{tree}".encode()).hexdigest()[:20]


# Build APK's walk, tv-smoke.sh, in its pieces (the classic look; Neon Home): what each looks at
SMOKE = [
    ([".github/scripts/tv-smoke.sh", ".github/scripts/os-dump.sh", ".github/scripts/UiDump.java"], "1,2,3,4,5"),
    ([J + "youtube/*", "third_party/smarttube/*", J + "overlay/*", J + "control/*", J + "tvtune/*", "native/siri-remote/*", J + "siri/*"], "5"),
    ([J + "livetv/*", "native/neon-jni/*", J + "fast/*", J + "ui/details/*", J + "ui/player/*", J + "data/player/*"], "1"),
    ([J + "ui/settings/*", J + "dream/*", J + "intro/*", J + "projectivy/*", J + "remote_input/*", "web/remote/*", J + "ui/theme/*"], "2"),
    ([J + "launcher/*Bluetooth*", J + "launcher/AppSwitcher*", J + "launcher/*Today*", J + "launcher/HomeIcons*", J + "launcher/IconRemix*",
      J + "launcher/TileScenes*", J + "launcher/ConsoleWake*", J + "launcher/NeonHomeSwitch*", J + "launcher/*Wake*", J + "launcher/*Widget*"], "4"),
    ([J + "launcher/*"], "3,4"),
    ([J + "ui/*", J + "data/*", J + "domain/*", J + "MainActivity.kt"], "1,2"),
    # (the OS's own things, which the Google TV app's OS look walks in its own workflow)
    ([J + "os/*", J + "jam/*", J + "dojo/*", "native/neon-jam/*", "third_party/airplay/*", "app/src/os/*"], ""),
    (["app/src/test/*", "tools/*", "docs/*", "*.md", "web/*", "apple/*", "windows/*", ".github/*", "tv-setup/*"], ""),
    (["*"], "1,2,3,4,5"),
]
SMOKE_PATHS = APK_PATHS + [".github/scripts/tv-smoke.sh", ".github/scripts/os-dump.sh", ".github/scripts/UiDump.java", ".github/scripts/siri-test.sh",
                           ".github/scripts/siri-sim.py", ".github/siri-test"]


def smoke():
    """Build APK: a release walks everything, except what passed on the very same files already (each
    piece leaves a mark when it passes); a push to dev walks what changed since dev was last green"""
    e = os.environ
    head = git("rev-parse", "HEAD").strip()
    tree = "\n".join(l for l in git("ls-tree", "-r", head, "--", *SMOKE_PATHS).splitlines() if "\tapp/src/test/" not in l and not l.endswith(".md"))
    key = hashlib.sha256(tree.encode()).hexdigest()[:20]
    words = words_of("tv-ci", e.get("MSG", "")) if e.get("EVENT") == "push" else []
    full = e.get("BRANCH") == "main" or e.get("IN_FULL") == "true" or "full" in words
    said = []
    if full:
        parts, siri = set("12345"), True
        said.append("a release: all of the walk")
    else:
        whole, some = last_green("build.yml", e.get("BRANCH", ""), head, "tv-ci")
        base, since = (whole[0], f"since run {whole[1]}") if whole else base_of(None, some, head, "origin/dev")
        files = [f for f in git("diff", "--name-only", base, head).split("\n") if f]
        parts, siri = set(), False
        for f in files:
            for globs, to in SMOKE:
                if any(fnmatch.fnmatchcase(f, g) for g in globs):
                    parts |= set(pieces("s", to))
                    break
            siri = siri or f.startswith(("native/siri-remote/", J + "siri/", ".github/siri-test/", ".github/scripts/siri-"))
        said.append(f"{len(files)} files changed {since} ({base[:8]})")
    asked = (e.get("IN_PIECES") or "auto").strip()
    if asked != "auto" and e.get("EVENT") != "push" and e.get("BRANCH") != "main":
        parts, siri = set(re.findall(r"[1-5]", asked)), False
        said.append(f"asked for: {asked}")
    done = []
    for part in sorted(parts) + (["siri"] if siri else []):
        for mode in (["full"] if full else ["full", "quick"]):
            if passed(f"passed-{part}-{mode}-{key}"):
                done.append(part)
                break
    parts -= set(done)
    siri = siri and "siri" not in done
    out = {"parts": json.dumps(sorted(parts)), "siri": str(siri).lower(), "mode": "full" if full else "quick", "key": key}
    with open(e.get("GITHUB_OUTPUT", "/dev/stdout"), "a") as f:
        for k, v in out.items():
            f.write(f"{k}={v}\n")
    said.append(f"to walk: pieces {out['parts']} ({out['mode']}) · Siri Remote {out['siri']}")
    if done:
        said.append(f"passed before on these very files, not walked again: {', '.join(done)}")
    print("\n".join(said))
    if e.get("GITHUB_STEP_SUMMARY"):
        with open(e["GITHUB_STEP_SUMMARY"], "a") as f:
            f.write("\n\n".join(said) + "\n")


def under(a, head):
    return a != head and subprocess.run(["git", "merge-base", "--is-ancestor", a, head], capture_output=True).returncode == 0


def last_green(workflow, branch, head, tag):
    """(the newest commit under head this workflow was green on with nothing left out, the newest
    it was green on at all), on this branch. A run whose tag left parts out ("[os-ci build]",
    "4k:none") says nothing of what it did not walk, so the next one still has that to look at"""
    from urllib.parse import quote
    try:
        runs = api(f"actions/workflows/{workflow}/runs?branch={quote(branch, safe='')}&status=success&per_page=30")["workflow_runs"]
    except Exception as e:
        print(f"the branch's earlier runs could not be read: {e}", file=sys.stderr)
        return None, None
    whole = some = None
    for r in runs:
        if not under(r["head_sha"], head):
            continue
        some = some or (r["head_sha"], r["run_number"])
        words = words_of(tag, (r.get("head_commit") or {}).get("message", ""))
        if not any(w == "build" or re.match(r"(4k|shots|motion):", w) for w in words):
            whole = (r["head_sha"], r["run_number"])
            break
    return whole, some


def base_of(whole, some, head, ref="origin/claude/project-thread-a33w5v"):
    """(commit to compare with, why that one)"""
    r = subprocess.run(["git", "merge-base", ref, head], capture_output=True, text=True)
    left = r.stdout.strip() if r.returncode == 0 and r.stdout.strip() != head else ""
    if whole and not (left and under(whole[0], left)):
        return whole[0], f"since run {whole[1]} ({whole[0][:8]}), the branch's last green one"
    if left:
        return left, f"since the branch left {ref[7:]} ({left[:8]})"
    if some:
        return some[0], f"since run {some[1]} ({some[0][:8]}), the branch's last green one (of a few parts)"
    for ref in ("origin/dev", "origin/main"):
        r = subprocess.run(["git", "merge-base", ref, head], capture_output=True, text=True)
        if r.returncode == 0 and r.stdout.strip() != head:
            return r.stdout.strip(), f"since the branch left {ref[7:]} ({r.stdout.strip()[:8]})"
    return git("rev-parse", "HEAD^").strip(), "in the last commit"


def passed(name):
    """The run of this repository's own that left this mark, or none"""
    try:
        for a in api(f"actions/artifacts?name={name}&per_page=5")["artifacts"]:
            # (this repository's own runs alone: a fork's pull request could leave one by the same name)
            ran = a["workflow_run"]
            if not a["expired"] and ran["head_repository_id"] == ran["repository_id"]:
                return str(a["workflow_run"]["id"])
    except Exception as e:
        print(f"no earlier {name} could be looked for: {e}", file=sys.stderr)
    return ""


def earlier_apk(key):
    """The run whose APK was built from the very same files"""
    return passed(f"apk-of-{key}")


def published_lately():
    """An OS version went out within the last 20 hours. A list that can't be read counts as one:
    a day without a version is better than one more by mistake"""
    from datetime import datetime, timedelta, timezone
    try:
        out = [r["created_at"] for r in api("releases?per_page=100") if r["tag_name"].startswith("os-v")]
    except Exception as e:
        print(f"the published versions could not be read: {e}", file=sys.stderr)
        return True
    return bool(out) and datetime.now(timezone.utc) - datetime.fromisoformat(max(out).replace("Z", "+00:00")) < timedelta(hours=20)


def words_of(tag, msg):
    m = re.search(r"\[" + tag + r"\b([^\]]*)\]", msg or "")
    return m.group(1).split() if m else []


def plan(edition, words, files, base, head, forced=None):
    auto, why = parts_for(files, base, head)
    kinds = {"4k": "k", "shots": "k", "motion": "m"}
    chosen = {"k": {p for k, p in auto if k == "k"}, "m": {p for k, p in auto if k == "m"}}
    health = module = False
    if any(fnmatch.fnmatchcase(f, g) for f in files for g in ("tools/sk3/*", ".github/scripts/os-privboot.sh",
           ".github/scripts/os-versions.sh", ".github/scripts/apk-version.py", J + "os/OsVersions*", J + "os/OsDowngrade*", "app/src/os/assets/os/*")):
        module = True
    if any(f in (".github/scripts/os-health.sh", J + "os/OsHealth.kt") for f in files):
        health = True
    if "full" in words:
        chosen = {k: set(pieces(k, FULL[edition][k])) for k in "km"}
        health, module = True, True
    if "build" in words:
        chosen, health, module = {"k": set(), "m": set()}, False, False
    for w in words + (forced or []):
        m = re.fullmatch(r"(\+?)(4k|shots|motion):(.*)", w)
        if m:
            k = kinds[m.group(2)]
            chosen[k] = (chosen[k] if m.group(1) else set()) | set(pieces(k, m.group(3)))
        elif w in ("health:yes", "health:true"):
            health = True
        elif w in ("health:no", "health:false"):
            health = False
        elif w in ("module:yes", "module:true"):
            module = True
        elif w in ("module:no", "module:false"):
            module = False
    if edition == "tv":
        chosen = {k: {TV_FOR[k].get(p, p) for p in v} & TV_PARTS[k] for k, v in chosen.items()}
        module = False
    return chosen, health, module, why


def main():
    if sys.argv[1] == "show":
        base, head = sys.argv[2], (sys.argv[3:] or ["HEAD"])[0]
        files = changed(base, head)
        chosen, health, module, why = plan("os", [], files, base, head)
        print(f"{len(files)} files · 4K {sorted(chosen['k'])} · motion {sorted(chosen['m'])} · health {health} · module {module}")
        for (k, p), fs in sorted(why.items()):
            print(f"  {'4K' if k == 'k' else 'motion'} {p}: {', '.join(os.path.basename(f) for f in fs[:6])}{' …' if len(fs) > 6 else ''}")
        return
    if sys.argv[1] == "smoke":
        return smoke()
    edition = sys.argv[1]
    e = os.environ
    head = git("rev-parse", "HEAD").strip()
    tag = {"os": "os-ci", "tv": "tv-ci"}[edition]
    base, since = base_of(*last_green({"os": "neon-os.yml", "tv": "tv-os.yml"}[edition], e.get("BRANCH", ""), head, tag), head,
                          "origin/dev" if edition == "tv" else "origin/claude/project-thread-a33w5v")
    files = changed(base, head)
    words = words_of(tag, e.get("MSG", ""))
    forced = []
    if e.get("EVENT") != "push":
        words = []
        if e.get("IN_FULL") == "true":
            words = ["full"]
        for name, word in (("IN_4K", "4k"), ("IN_SHOTS", "shots"), ("IN_MOTION", "motion"), ("IN_HEALTH", "health"), ("IN_MODULE", "module")):
            v = (e.get(name) or "").strip()
            if v and v != "auto":
                forced.append(f"{word}:{v}")
    # (the OS branch's builds go to the box: the module comes with every change to the app)
    if edition == "os" and e.get("BRANCH") == "claude/project-thread-a33w5v" and "build" not in words and any(f.startswith("app/") for f in files):
        words.insert(0, "module:yes")
    chosen, health, module, why = plan(edition, words, files, base, head, forced)
    # Published, so the box can always go back to it: when asked for, and by itself on the OS branch
    # once a day. What is published has its module and has been through the boot and the way back
    asked = "release:yes" in words or e.get("IN_RELEASE") == "true"
    release = edition == "os" and (asked or (e.get("EVENT") == "push" and e.get("BRANCH") == "claude/project-thread-a33w5v"
                                             and module and "release:no" not in words and not published_lately()))
    module = module or release
    # A build for the emulator's walks alone leaves R8's optimiser out (proguard-quick.pro). Never what
    # goes to a box or a TV (the OS branch, dev), never what is measured, never a full run
    quick = not (health or module or "full" in words or e.get("BRANCH") in ("claude/project-thread-a33w5v", "dev", "main"))
    key = apk_key(head, edition, quick)
    # (an optimised one from the same files does as well)
    # (a published version is built anew: its number is this run's own)
    run = "" if release else (earlier_apk(apk_key(head, edition, False)) if quick else "") or earlier_apk(key)
    code = any(f.startswith(("app/", "native/", "third_party/", "gradle", "build.gradle", "settings.gradle")) for f in files)
    out = {
        "four_k": json.dumps(sorted(chosen["k"])), "shots": json.dumps(sorted(chosen["k"])),
        "motion": json.dumps(sorted(chosen["m"])),
        "health": str(health).lower(), "module": str(module).lower(),
        # (the unit tests run when code or tests changed, or when nothing could be told)
        "tests": str(code or not files or release or "full" in words).lower(),
        "phone": str(any(f.startswith(("web/remote", "web/test/remote", J + "remote_input/")) for f in files) or "full" in words).lower(),
        "release": str(release).lower(), "apk_key": key, "apk_run": run, "quick": str(quick).lower(),
    }
    with open(e.get("GITHUB_OUTPUT", "/dev/stdout"), "a") as f:
        for k, v in out.items():
            f.write(f"{k}={v}\n")
    lines = [f"**{len(files)} files changed** {since}",
             f"stills {out['four_k']} · motion {out['motion']} · health {out['health']} · module {out['module']} · unit tests {out['tests']} · published {out['release']}",
             f"APK: {'taken from run ' + out['apk_run'] + ', nothing in it changed' if out['apk_run'] else 'built' + (' the quick way, not optimised' if quick else '')} ({key})"]
    for (k, p), fs in sorted(why.items()):
        lines.append(f"- {'stills' if k == 'k' else 'motion'} {p}: {', '.join(os.path.basename(f) for f in fs[:8])}{' …' if len(fs) > 8 else ''}")
    if words or forced:
        lines.append(f"asked for: {' '.join(words + forced)}")
    print("\n".join(lines))
    if e.get("GITHUB_STEP_SUMMARY"):
        with open(e["GITHUB_STEP_SUMMARY"], "a") as f:
            f.write("\n\n".join(lines[:3]) + "\n\n" + "\n".join(lines[3:]) + "\n")


if __name__ == "__main__":
    main()
