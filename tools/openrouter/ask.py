#!/usr/bin/env python3
"""Ask a model on OpenRouter and print the reply. Coding helper for Ace work; not part of the app.

usage: ask.py "your prompt"     or     echo "prompt" | ask.py
       ask.py -m other/model "prompt"

Key: set OPENROUTER_API_KEY, or save it as a network secret for openrouter.ai
(the proxy then adds it and this script sends a placeholder). Never commit or print the key.
"""
import json, os, sys, urllib.request, urllib.error

# Free models only (the OpenRouter account has no credit). Tried in order; a busy one (429/404) is skipped.
FREE = ["nvidia/nemotron-3-ultra-550b-a55b:free", "z-ai/glm-5.3:free", "google/gemma-4-31b-it:free"]

def main():
    args = sys.argv[1:]
    models = FREE
    if len(args) >= 2 and args[0] in ("-m", "--model"):
        models, args = [args[1]], args[2:]
    prompt = " ".join(args) if args else sys.stdin.read()
    if not prompt.strip():
        sys.exit(__doc__)
    key = os.environ.get("OPENROUTER_API_KEY") or "sk-or-placeholder"
    for i, model in enumerate(models):
        try:
            print(ask(key, model, prompt)); return
        except urllib.error.HTTPError as e:
            msg = f"{model}: HTTP {e.code}: {e.read().decode(errors='replace')[:300]}"
            if e.code in (404, 429) and i + 1 < len(models):
                print(msg[:120], "- trying next", file=sys.stderr); continue
            sys.exit(msg)

def ask(key, model, prompt):
    req = urllib.request.Request(
        "https://openrouter.ai/api/v1/chat/completions",
        data=json.dumps({"model": model, "messages": [{"role": "user", "content": prompt}]}).encode(),
        headers={"Authorization": f"Bearer {key}", "Content-Type": "application/json", "X-Title": "Ace dev helper"},
    )
    with urllib.request.urlopen(req, timeout=300) as r:
        j = json.load(r)
    if "error" in j:
        sys.exit(f"error: {j['error']}")
    return j["choices"][0]["message"]["content"]

if __name__ == "__main__":
    main()
