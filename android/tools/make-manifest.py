#!/usr/bin/env python3
"""Puts the built APKs in updates/ and writes updates/latest.json for the version in build.gradle.kts.

    python3 android/tools/make-manifest.py notes.txt

Run it on top of the last release's commit: that version joins the "older" list (the last 3, for
Settings > Go back to), pinned to that commit so its file never changes. "previous" is the same as
the first of them, for Ace 3.0.12 and before.
"""
import hashlib, json, re, shutil, subprocess, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RAW = "https://raw.githubusercontent.com/amitay1q2w3e/ace-app"
BROKEN = {"3.0.6"}  # closes while starting
FILES = {"arm64": ("Ace-release.apk", "Ace-arm64.apk"), "32bit": ("Ace-release-armeabi-v7a.apk", "Ace-32bit.apk")}

def key(v): return tuple(int(x) for x in v.split("."))

def main():
    notes = Path(sys.argv[1]).read_text(encoding="utf-8").strip()
    version = re.search(r'versionName = "([\d.]+)"', (ROOT / "android/app/build.gradle.kts").read_text()).group(1)
    path = ROOT / "updates/latest.json"
    # The committed manifest, so running this twice gives the same result.
    old = json.loads(subprocess.check_output(["git", "show", "HEAD:updates/latest.json"], cwd=ROOT))
    if key(version) <= key(old["version"]):
        sys.exit(f"Version {version} is not newer than the published {old['version']}")
    commit = subprocess.check_output(["git", "log", "-1", "--format=%H", "--", "updates/latest.json"], cwd=ROOT, text=True).strip()
    last = {"version": old["version"], "apks": {
        a: {"url": f"{RAW}/{commit}/{f['path']}", "sha256": f["sha256"], "size": f["size"]} for a, f in old["apks"].items()}}
    older = [last] + (old.get("older") or [old["previous"]] if old.get("older") or old.get("previous") else [])
    older = [v for v in older if v["version"] not in BROKEN][:3]
    apks = {}
    for abi, (built, name) in FILES.items():
        src, dst = ROOT / "android/dist" / built, ROOT / "updates" / name
        shutil.copyfile(src, dst)
        data = dst.read_bytes()
        apks[abi] = {"path": f"updates/{name}", "size": len(data), "sha256": hashlib.sha256(data).hexdigest()}
    path.write_text(json.dumps({"version": version, "notes": notes, "apks": apks, "previous": older[0], "older": older}, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"updates/latest.json: {version}, older: {', '.join(v['version'] for v in older)}")

main()
