"""Reads a translation from a GitHub issue (ISSUE_BODY) and merges it into lang/<code>.json.

Run by .github/workflows/translations.yml. The issue text is untrusted: only known English keys are kept, values are
plain text with limits, and nothing from the issue is ever run. Writes GITHUB_OUTPUT: ok, lang, message.
"""
import json, os, re, sys, pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent / "lang"
OWNER = os.environ.get("REPO_OWNER", "").lower()
AUTHOR = os.environ.get("ISSUE_AUTHOR", "").lower()
body = os.environ.get("ISSUE_BODY", "") or ""

def out(ok, lang="", message=""):
    p = os.environ.get("GITHUB_OUTPUT")
    message = message.replace("\r", " ").strip()
    if p:
        with open(p, "a", encoding="utf-8") as f:
            f.write(f"ok={'true' if ok else 'false'}\nlang={lang}\n")
            f.write("message<<ACE_EOF\n" + message + "\nACE_EOF\n")
    print(ok, lang, message)
    sys.exit(0)

m = re.search(r"```(?:json)?\s*(\{.*\})\s*```", body, re.S) or re.search(r"(\{.*\})", body, re.S)
if not m:
    out(False, message="No translation found. Paste the text Ace copied (it starts with `{`) inside the json block.")
try:
    data = json.loads(m.group(1))
except Exception as e:
    out(False, message="The translation isn't complete JSON. Copy it again from Ace (Share with everyone) and paste it whole.")

code = str(data.get("language", "")).strip().lower()
name = re.sub(r"[\x00-\x1f<>]", "", str(data.get("name", "")).strip())[:40]
words = data.get("words")
if not re.fullmatch(r"[a-z]{2,3}(-[a-z0-9]{2,4})?", code) or code in ("en", "index"):
    out(False, message="The language code isn't valid. Use a short code like `fr`, `th` or `pt-br`.")
if not name or not isinstance(words, dict):
    out(False, message="The translation needs a language name and its words.")

keys = set(json.loads((ROOT / "en.json").read_text(encoding="utf-8")))
clean = {}
for k, v in list(words.items())[:5000]:
    if k in keys and isinstance(v, str):
        v = re.sub(r"[\x00-\x09\x0b-\x1f\x7f]", "", v).strip()[:600]
        if v:
            clean[k] = v
if not clean:
    out(False, message="None of the words match Ace's English texts.")

path = ROOT / f"{code}.json"
old = json.loads(path.read_text(encoding="utf-8")) if path.exists() else {"language": code, "name": name, "words": {}}
have = old.get("words", {})
is_owner = OWNER and AUTHOR == OWNER
added = changed = held = 0
for k, v in clean.items():
    if k not in have or not have[k]:
        have[k] = v; added += 1
    elif have[k] != v:
        if is_owner:
            have[k] = v; changed += 1
        else:
            held += 1
if not path.exists() or is_owner:
    old["name"] = name
old["language"] = code
old["words"] = {k: have[k] for k in sorted(have, key=lambda x: list(keys).index(x) if x in keys else 1e9) if k in keys}
path.write_text(json.dumps(old, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")

index = []
for f in sorted(ROOT.glob("*.json")):
    if f.stem in ("en", "index"):
        continue
    d = json.loads(f.read_text(encoding="utf-8"))
    index.append({"id": f.stem, "name": d.get("name", f.stem), "count": sum(1 for x in d.get("words", {}).values() if x)})
(ROOT / "index.json").write_text(json.dumps(index, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")

msg = f"Thank you! {old['name']} ({code}): {added} new words added" + (f", {changed} changed" if changed else "") + \
      f". Everyone gets them the next time Ace opens."
if held:
    msg += f" {held} words that already had a translation were left as they were; the owner can change those."
out(True, code, msg)
