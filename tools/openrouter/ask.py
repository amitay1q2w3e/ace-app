#!/usr/bin/env python3
"""Ask a model on OpenRouter and print the reply. Coding helper for Ace work; not part of the app.

usage: ask.py "your prompt"     or     echo "prompt" | ask.py
       ask.py -m other/model "prompt"

Key: set OPENROUTER_API_KEY, or save it as a network secret for openrouter.ai
(the proxy then adds it and this script sends a placeholder). Never commit or print the key.
"""
import json, os, sys, urllib.request, urllib.error

MODEL = "deepseek/deepseek-v4.1-flash-1214:free"

def main():
    args = sys.argv[1:]
    model = MODEL
    if len(args) >= 2 and args[0] in ("-m", "--model"):
        model, args = args[1], args[2:]
    prompt = " ".join(args) if args else sys.stdin.read()
    if not prompt.strip():
        sys.exit(__doc__)
    key = os.environ.get("OPENROUTER_API_KEY") or "sk-or-placeholder"
    req = urllib.request.Request(
        "https://openrouter.ai/api/v1/chat/completions",
        data=json.dumps({"model": model, "messages": [{"role": "user", "content": prompt}]}).encode(),
        headers={"Authorization": f"Bearer {key}", "Content-Type": "application/json", "X-Title": "Ace dev helper"},
    )
    try:
        with urllib.request.urlopen(req, timeout=300) as r:
            j = json.load(r)
    except urllib.error.HTTPError as e:
        sys.exit(f"HTTP {e.code}: {e.read().decode(errors='replace')[:400]}")
    if "error" in j:
        sys.exit(f"error: {j['error']}")
    print(j["choices"][0]["message"]["content"])

if __name__ == "__main__":
    main()
