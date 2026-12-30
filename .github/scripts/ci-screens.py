#!/usr/bin/env python3
"""Puts a run's screenshots, clips and logs on their branch, and keeps there what the parts this
run left out had taken before: a run walks only what its change touches now, and the branch still
shows the whole OS. PARTS.json says which run each part's files are from; RUN.txt says it in words.

  ci-screens.py <folder of part folders> <prefix> <branch> <title>
(<folder>/<prefix><part>/... as download-artifact leaves them, one folder an artifact)
"""
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile

folder, prefix, branch, title = sys.argv[1:5]
run, sha = os.environ["GITHUB_RUN_NUMBER"], os.environ["GITHUB_SHA"]
url = f"https://x-access-token:{os.environ['GITHUB_TOKEN']}@github.com/{os.environ['GITHUB_REPOSITORY']}.git"
new = sorted(d for d in os.listdir(folder) if d.startswith(prefix)) if os.path.isdir(folder) else []
if not new:
    print(f"nothing for {branch}")
    sys.exit(0)

site = tempfile.mkdtemp()
parts = {}
if subprocess.run(["git", "clone", "-q", "--depth", "1", "--branch", branch, url, site], capture_output=True).returncode == 0:
    try:
        parts = json.load(open(f"{site}/PARTS.json"))
    except (OSError, ValueError):
        # (a branch from before the parts were told apart: nothing says what is whose)
        parts = {}
shutil.rmtree(f"{site}/.git", ignore_errors=True)
known = {f for p in parts.values() for f in p["files"]}
for root, _, names in os.walk(site):
    for n in names:
        f = os.path.relpath(os.path.join(root, n), site)
        if f not in known:
            os.remove(os.path.join(root, n))

for d in new:
    part = d[len(prefix):]
    for f in parts.pop(part, {"files": []})["files"]:
        if os.path.exists(f"{site}/{f}"):
            os.remove(f"{site}/{f}")
    # a letter and its pieces show the same screens: a whole letter takes its pieces' place
    if part[-1:].isalpha():
        for p in [p for p in parts if p[-1].isdigit() and p[:-1] == part]:
            for f in parts.pop(p)["files"]:
                if os.path.exists(f"{site}/{f}"):
                    os.remove(f"{site}/{f}")
    files = []
    for root, _, names in os.walk(f"{folder}/{d}"):
        for n in names:
            f = os.path.relpath(os.path.join(root, n), f"{folder}/{d}")
            os.makedirs(os.path.dirname(f"{site}/{f}") or site, exist_ok=True)
            shutil.copyfile(os.path.join(root, n), f"{site}/{f}")
            files.append(f)
    # (and a piece takes over from its whole letter what it shows itself, whatever number it had there)
    if part[-1:].isdigit() and part[:-1] in parts:
        bare = {re.sub(r"^\d+-", "", f) for f in files}
        old = parts[part[:-1]]
        for f in [f for f in old["files"] if f not in files and re.sub(r"^\d+-", "", f) in bare]:
            old["files"].remove(f)
            if os.path.exists(f"{site}/{f}"):
                os.remove(f"{site}/{f}")
    for p in parts.values():
        p["files"] = [f for f in p["files"] if f not in files]
    parts[part] = {"run": run, "sha": sha, "files": sorted(files)}

parts = {p: v for p, v in sorted(parts.items()) if v["files"]}
json.dump(parts, open(f"{site}/PARTS.json", "w"), indent=0)
with open(f"{site}/RUN.txt", "w") as f:
    f.write(f"run {run} · {sha}\n")
    for p, v in parts.items():
        f.write(f"part {p}: run {v['run']} · {v['sha'][:8]} · {len(v['files'])} files{'' if v['run'] == run else ' (from before: this run did not walk it)'}\n")
with open(f"{site}/FAILURES.txt", "w") as f:
    # (this run's alone: an old part's failures were that run's)
    for p, v in parts.items():
        for n in v["files"]:
            if v["run"] == run and os.path.basename(n).startswith("FAILURES-"):
                f.write(open(f"{site}/{n}").read())
if not os.path.getsize(f"{site}/FAILURES.txt"):
    os.remove(f"{site}/FAILURES.txt")


def git(*a):
    subprocess.run(["git", "-C", site, *a], check=True)


git("init", "-q", "-b", branch)
git("config", "user.name", "neon-tokyo-ci")
git("config", "user.email", "ci@users.noreply.github.com")
git("add", "-A")
git("commit", "-q", "-m", f"{title}, run {run}")
git("push", "-q", "-f", url, branch)
print(open(f"{site}/RUN.txt").read())
