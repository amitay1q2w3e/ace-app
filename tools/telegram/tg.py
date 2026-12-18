"""Sends messages and files to the user's Telegram bot. Never prints the token or the request URL.
usage: tg.py message TEXTFILE | document PATH [CAPTION] | album CAPTIONFILE PNG... | video MP4 CAPTIONFILE [THUMB.jpg]
"""
import json, os, subprocess, sys

TOKEN = os.environ['TELEGRAM_BOT_TOKEN']; CHAT = os.environ['TELEGRAM_CHAT_ID']

def call(method, fields, files=()):
    cmd = ['curl', '-sS', '--max-time', '900', '--form-string', f'chat_id={CHAT}']
    for k, v in fields.items():
        cmd += ['--form-string', f'{k}={v}']
    for k, path in files:
        cmd += ['-F', f'{k}=@{path}']
    cmd.append(f'https://api.telegram.org/bot{TOKEN}/{method}')
    r = subprocess.run(cmd, capture_output=True, text=True)
    err = r.stderr.replace(TOKEN, '<token>')
    try:
        j = json.loads(r.stdout)
    except Exception:
        print(method, 'FAILED: no JSON; curl exit', r.returncode, err[:300]); return None
    if not j.get('ok'):
        print(method, 'FAILED:', j.get('error_code'), j.get('description')); return None
    res = j['result']
    ids = [m['message_id'] for m in res] if isinstance(res, list) else [res.get('message_id')]
    print(method, 'ok, message ids', ids)
    return res

kind = sys.argv[1]
if kind == 'message':
    call('sendMessage', {'text': open(sys.argv[2], encoding='utf-8').read(), 'disable_web_page_preview': 'true'})
elif kind == 'document':
    f = {'caption': sys.argv[3]} if len(sys.argv) > 3 else {}
    call('sendDocument', f, [('document', sys.argv[2])])
elif kind == 'album':
    caps = [l.rstrip('\n') for l in open(sys.argv[2], encoding='utf-8')]
    pngs = sys.argv[3:]
    for start in range(0, len(pngs), 10):
        chunk = pngs[start:start + 10]
        media, files = [], []
        for i, p in enumerate(chunk):
            item = {'type': 'photo', 'media': f'attach://p{i}'}
            c = caps[start + i] if start + i < len(caps) else ''
            if c: item['caption'] = c
            media.append(item); files.append((f'p{i}', p))
        call('sendMediaGroup', {'media': json.dumps(media)}, files)
elif kind == 'video':
    fields = {'caption': open(sys.argv[3], encoding='utf-8').read(), 'supports_streaming': 'true',
              'width': '1920', 'height': '1080', 'duration': '36'}
    files = [('video', sys.argv[2])]
    if len(sys.argv) > 4:
        files.append(('thumbnail', sys.argv[4]))
    call('sendVideo', fields, files)
