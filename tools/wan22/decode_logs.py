#!/usr/bin/env python3
"""Reassemble files that a GPU container printed into its log as base64.

The container prints, per file:
    FILE <name> <size_bytes> <sha256hex>
    B64 <name> <index> <chunk>        (3000-char chunks, index from 0)
    END <name>
and finally 'ALLDONE <seconds>'.

The saved log may be SSE ('data: ...'), JSON-wrapped ('data: {"log": "..."}'),
plain text, with duplicates, noise, CRLF, or several partial fetches.

Usage:
    python3 tools/wan22/decode_logs.py <log> [<log> ...] --out <dir>

Exit 0 only if every FILE announced in the logs decoded with matching size and
sha256. Stdlib only.
"""
import argparse
import base64
import hashlib
import json
import os
import re
import sys

B64_RE = re.compile(r'B64 (\S+) (\d+) ([A-Za-z0-9+/=]+)')
FILE_RE = re.compile(r'FILE (\S+) (\d+) ([0-9a-fA-F]{64})')
ALLDONE_RE = re.compile(r'ALLDONE (\S+)')


def _json_strings(obj):
    if isinstance(obj, str):
        yield obj
    elif isinstance(obj, dict):
        for v in obj.values():
            yield from _json_strings(v)
    elif isinstance(obj, list):
        for v in obj:
            yield from _json_strings(v)


def _candidates(line):
    """Yield text variants of one raw log line to search in."""
    yield line
    # JSON payloads (after 'data:' or anywhere a '{' / '"' starts)
    s = line.strip()
    if s.startswith('data:'):
        s = s[5:].strip()
    for start in {0, s.find('{'), s.find('[')} - {-1}:
        try:
            obj = json.loads(s[start:])
        except ValueError:
            continue
        for txt in _json_strings(obj):
            yield txt
    # Crude unescape fallback for escaped-but-not-parseable JSON fragments
    if '\\' in line:
        yield (line.replace('\\/', '/').replace('\\r', '\n')
               .replace('\\n', '\n').replace('\\u002F', '/')
               .replace('\\u002f', '/'))


def parse_logs(paths):
    files = {}    # name -> (size, sha)
    chunks = {}   # name -> {index: chunk}
    alldone = None
    for p in paths:
        with open(p, 'r', encoding='utf-8', errors='replace', newline='') as f:
            data = f.read()
        for raw in re.split(r'\r\n|\r|\n', data):
            if not raw:
                continue
            for cand in _candidates(raw):
                for sub in cand.splitlines():
                    for m in FILE_RE.finditer(sub):
                        files[m.group(1)] = (int(m.group(2)), m.group(3).lower())
                    for m in B64_RE.finditer(sub):
                        name, idx, chunk = m.group(1), int(m.group(2)), m.group(3)
                        d = chunks.setdefault(name, {})
                        if len(chunk) > len(d.get(idx, '')):
                            d[idx] = chunk
                    m = ALLDONE_RE.search(sub)
                    if m:
                        alldone = m.group(1)
    return files, chunks, alldone


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__,
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('logs', nargs='+')
    ap.add_argument('--out', required=True)
    a = ap.parse_args(argv)

    files, chunks, alldone = parse_logs(a.logs)
    print(f'logs={len(a.logs)} files_announced={len(files)} '
          f'alldone={alldone if alldone is not None else "not seen"}')
    orphans = sorted(set(chunks) - set(files))
    for name in orphans:
        print(f'MISSING FILE line  {name}: {len(chunks[name])} chunks but no '
              f'FILE header (add the log part that has it)')
    if not files:
        print('FAIL no FILE lines found')
        return 1

    os.makedirs(a.out, exist_ok=True)
    all_ok = not orphans
    for name in sorted(files):
        size, sha = files[name]
        d = chunks.get(name, {})
        last = max(d) if d else -1
        # expected chunk count from size: ceil(4*ceil(size/3) / 3000)
        b64len = 4 * ((size + 2) // 3)
        expected = max(1, (b64len + 2999) // 3000)
        n = max(expected, last + 1)
        missing = [i for i in range(n) if i not in d]
        if missing:
            all_ok = False
            shown = missing if len(missing) <= 50 else missing[:50] + ['...']
            print(f'MISSING {len(missing)} chunks  {name}  (have {len(d)}/{n}) '
                  f'indexes: {shown}')
            continue
        short = [i for i in range(n - 1) if len(d[i]) != 3000]
        blob = ''.join(d[i] for i in range(n))
        try:
            raw = base64.b64decode(blob, validate=True)
        except (ValueError, base64.binascii.Error) as e:
            all_ok = False
            print(f'SHA MISMATCH  {name}  (base64 decode failed: {e}; '
                  f'short chunks: {short})')
            continue
        got_sha = hashlib.sha256(raw).hexdigest()
        if len(raw) != size or got_sha != sha:
            all_ok = False
            print(f'SHA MISMATCH  {name}  size {len(raw)} vs {size}, '
                  f'sha {got_sha[:12]} vs {sha[:12]}'
                  + (f'; short chunks: {short}' if short else ''))
            continue
        dest = os.path.join(a.out, os.path.basename(name))
        with open(dest, 'wb') as f:
            f.write(raw)
        print(f'OK  {name}  {size} bytes  sha256 {sha[:12]}  -> {dest}')
    return 0 if all_ok else 1


if __name__ == '__main__':
    sys.exit(main())
