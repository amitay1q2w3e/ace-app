#!/usr/bin/env python3
"""Rent a GPU on Lium (lium.io), run a job folder on it, get the files back, delete the pod.

  python3 tools/wan22/lium.py nodes [--min-vram 24] [--max-price 1.0]
  python3 tools/wan22/lium.py pods
  python3 tools/wan22/lium.py rent tools/wan22/job [--gpu RTX4090] [--minutes 60] [--max-cost 1.00] [--yes]
  python3 tools/wan22/lium.py watch POD_ID --out out/wan22 [--every 60]
  python3 tools/wan22/lium.py logs POD_ID [--out pod.log]
  python3 tools/wan22/lium.py rm POD_ID

rent without --yes is a dry run: Lium picks the cheapest matching node and this prints
its price and the most the run can cost. Nothing is rented. With --yes it uploads the
job folder as the Docker build context, rents that node and schedules its removal
--minutes after the rent request (billing starts at the request, not when it runs).
watch polls the pod log, rebuilds the output files when ALLDONE appears, then deletes
the pod.

API key: sent as the X-API-Key header from $LIUM_API_KEY. In a Claude Code cloud session
where the key is saved as a network secret for lium.io, leave it unset: the proxy adds
it. This script never prints the key. Stdlib only (plus `cryptography` or ssh-keygen,
once, to make the throwaway SSH key that Lium requires).
"""
import argparse
import datetime as dt
import io
import json
import math
import os
import re
import subprocess
import sys
import tarfile
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid

API = 'https://lium.io/api'
HERE = os.path.dirname(os.path.abspath(__file__))
FALLBACK_IMAGE = 'daturaai/pytorch:2.11.0-py3.12-cuda12.8-devel-ubuntu24.04-dind-lium1'
KEY_DIR = os.path.expanduser('~/.cache/wan22')
BODY_WARN = 60_000  # earlier runs saw POST bodies over 64 KB fail through a proxy


def call(method, path, body=None, raw=None, ctype='application/json', headers=None,
         timeout=90, text=False, retries=0):
    h = {'X-API-Key': os.environ.get('LIUM_API_KEY') or 'dummy', 'Accept': 'application/json'}
    data = None
    if body is not None:
        data, h['Content-Type'] = json.dumps(body).encode(), 'application/json'
    elif raw is not None:
        data, h['Content-Type'] = raw, ctype
    h.update(headers or {})
    for attempt in range(retries + 1):
        req = urllib.request.Request(API + path, data=data, method=method, headers=h)
        try:
            with urllib.request.urlopen(req, timeout=timeout) as r:
                code, b = r.status, r.read()
            break
        except urllib.error.HTTPError as e:
            code, b = e.code, e.read()
            break
        except (urllib.error.URLError, TimeoutError, ConnectionError) as e:
            if attempt == retries:
                sys.exit(f'network error on {method} {path}: {e}')
            time.sleep(5 * (attempt + 1))
    s = b.decode('utf-8', 'replace')
    if text:
        return code, s
    try:
        return code, (json.loads(s) if s.strip() else {})
    except ValueError:
        return code, s


def die(msg, payload=None):
    if isinstance(payload, dict):
        keep = {k: payload[k] for k in ('code', 'constraint', 'message', 'hint', 'detail',
                                        'validation_errors') if k in payload}
        msg += '\n' + json.dumps(keep or payload, indent=1)[:2000]
    elif payload:
        msg += '\n' + str(payload)[:2000]
    sys.exit(msg)


def vram_gb(node):
    det = ((node.get('specs') or {}).get('gpu') or {}).get('details') or [{}]
    return round((det[0].get('capacity') or 0) / 1024)


def cmd_nodes(a):
    code, ex = call('GET', '/executors?view=summary&size=1000')
    if code != 200 or not isinstance(ex, list):
        die(f'GET /executors -> {code}', ex)
    groups = {}
    for e in ex:
        price = e.get('price_per_gpu')
        if price is None or price > a.max_price or vram_gb(e) < a.min_vram:
            continue
        groups.setdefault(e.get('machine_name'), []).append(
            (price, vram_gb(e), e.get('effective_download_speed_mbps') or 0))
    print(f"{'$/GPU-h':>8} {'VRAM':>5} {'nodes':>5} {'best Mbps':>9}  GPU")
    for name, g in sorted(groups.items(), key=lambda kv: min(kv[1])[0]):
        g.sort()
        print(f'{g[0][0]:>8.2f} {g[0][1]:>4}G {len(g):>5} {max(x[2] for x in g):>9.0f}  {name}')


def cmd_pods(a):
    code, pods = call('GET', '/pods')
    if code != 200:
        die(f'GET /pods -> {code}', pods)
    if not pods:
        print('no pods')
    for p in pods or []:
        print(p.get('id'), p.get('pod_name'), p.get('status'), p.get('gpu_name'),
              '| price/h', p.get('price'), '| spent', p.get('spend_to_date'),
              '| removal', p.get('removal_scheduled_at') or p.get('removal_at'))


def public_key(path):
    if path:
        return open(os.path.expanduser(path)).read().strip()
    priv = os.path.join(KEY_DIR, 'id_ed25519')
    if not os.path.exists(priv + '.pub'):
        os.makedirs(KEY_DIR, exist_ok=True)
        try:
            from cryptography.hazmat.primitives import serialization as s
            from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
            k = Ed25519PrivateKey.generate()
            fd = os.open(priv, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
            os.write(fd, k.private_bytes(s.Encoding.PEM, s.PrivateFormat.OpenSSH, s.NoEncryption()))
            os.close(fd)
            pub = k.public_key().public_bytes(s.Encoding.OpenSSH, s.PublicFormat.OpenSSH).decode()
            open(priv + '.pub', 'w').write(pub + ' wan22\n')
        except ImportError:
            subprocess.run(['ssh-keygen', '-q', '-t', 'ed25519', '-N', '', '-C', 'wan22', '-f', priv],
                           check=True)
    return open(priv + '.pub').read().strip()


def build_context(job):
    """gzipped tar of the job folder. USTAR, not PAX: a PAX header made a rent fail."""
    buf = io.BytesIO()
    with tarfile.open(fileobj=buf, mode='w:gz', format=tarfile.USTAR_FORMAT) as t:
        for root, dirs, files in os.walk(job):
            dirs[:] = sorted(d for d in dirs if not d.startswith('.') and d != '__pycache__')
            for f in sorted(files):
                if f.startswith('.') or f.endswith('.mp4'):
                    continue
                p = os.path.join(root, f)
                ti = tarfile.TarInfo(os.path.relpath(p, job))
                ti.size, ti.mode, ti.mtime = os.path.getsize(p), 0o755 if f.endswith('.sh') else 0o644, 0
                ti.uid = ti.gid = 0
                ti.uname = ti.gname = 'root'
                with open(p, 'rb') as fh:
                    t.addfile(ti, fh)
    return buf.getvalue()


def dockerfile(image):
    return f'FROM {image}\nCOPY . /job\nWORKDIR /job\nCMD ["bash", "/job/setup.sh"]\n'


def base_image(node):
    """The node's pre-pulled PyTorch image, so the build does not download ~9 GB."""
    name = node.get('machine_name')
    drv = ((node.get('specs') or {}).get('gpu') or {}).get('driver')
    if name and drv:
        q = urllib.parse.urlencode({'gpu_model': name, 'driver_version': drv, 'include_pre_pull': 'true'})
        code, imgs = call('GET', '/executors/default-docker-image?' + q)
        if code == 200 and isinstance(imgs, list) and imgs:
            pick = ([i for i in imgs if i.get('pre_pull')] or imgs)[0]
            return f"{pick['docker_image']}:{pick['docker_image_tag']}"
    return FALLBACK_IMAGE


def check_job(job):
    if not os.path.isfile(os.path.join(job, 'setup.sh')):
        die(f'no setup.sh in {job}')
    sj = os.path.join(job, 'shots.json')
    if os.path.isfile(sj):
        cfg = json.load(open(sj))
        names = [cfg.get('image')] + [s.get('image') for s in cfg.get('shots', []) if isinstance(s, dict)]
        missing = [n for n in names if n and not os.path.isfile(os.path.join(job, n))]
        if missing:
            die('missing in the job folder: ' + ', '.join(missing))
        if not cfg.get('shots'):
            die('shots.json has no shots')


def cmd_rent(a):
    job = os.path.abspath(a.job)
    check_job(job)
    ctx = build_context(job)
    pub = public_key(a.ssh_key)
    hours = max(1, math.ceil(a.minutes / 60))
    name = 'wan22-' + dt.datetime.now(dt.timezone.utc).strftime('%m%d-%H%M%S')
    spec = {'pod_name': name, 'gpu_type': a.gpu, 'gpu_count': 1,
            'min_download_mbps': a.min_download, 'max_price_per_gpu_hour': a.max_price,
            'termination_hours': hours, 'user_public_key': [pub], 'dry_run': True}
    if a.min_vram:  # a "24 GB" card reports 23.99, so min 24 would drop every RTX 4090
        spec['min_vram_gb'] = a.min_vram
    code, r = call('POST', '/executors/rent-by-spec', body=spec)
    if code != 200 or not isinstance(r, dict) or not r.get('success'):
        die(f'no node matches (rent-by-spec dry run -> {code})', r)
    node = r.get('selected_executor') or {}
    if not node.get('id'):
        die('dry run returned no node', r)
    if not (node.get('specs') or {}).get('gpu'):  # fill in specs from the catalogue
        c2, ex = call('GET', '/executors?view=summary&size=1000')
        node = next((e for e in (ex if isinstance(ex, list) else []) if e.get('id') == node['id']), node)
    price = float(node.get('price_per_gpu') or r.get('price_per_hour') or 0)
    max_cost = price * a.minutes / 60
    image = a.image or base_image(node)
    loc = (node.get('location') or {}).get('country', '?')
    print(f"node      {node['id']}  {node.get('machine_name')}  {vram_gb(node)} GB  {loc}")
    print(f"price     {price:.2f} USD/h   download {node.get('effective_download_speed_mbps') or 0:.0f} Mbit/s")
    print(f'limit     removal {a.minutes} min after the rent request -> at most {max_cost:.2f} USD '
          f'(backstop: termination after {hours} h)')
    print(f'image     {image}')
    print(f'context   {len(ctx)} bytes from {job}')
    if r.get('notice_warning'):
        print('notice   ', r['notice_warning'])
    if len(ctx) > BODY_WARN:
        print(f'warning   build context over {BODY_WARN} bytes: shrink images (WebP) if the upload fails')
    if max_cost > a.max_cost:
        die(f'refused: {max_cost:.2f} USD is over --max-cost {a.max_cost:.2f}')
    if not a.yes:
        print('DRY RUN: nothing rented. Add --yes to rent this node.')
        return
    code, up = call('POST', '/build-contexts', raw=ctx, ctype='application/gzip', timeout=180, retries=2)
    if code not in (200, 201) or not isinstance(up, dict) or not up.get('sha256'):
        die(f'build context upload -> {code}', up)
    body = {'pod_name': name, 'gpu_count': 1, 'user_public_key': [pub], 'termination_hours': hours,
            'dockerfile_content': dockerfile(image), 'build_context_sha256': up['sha256'],
            'expected_price_per_gpu_hour': price}
    t_rent = dt.datetime.now(dt.timezone.utc)
    # Same Idempotency-Key on every retry: a retry can never rent a second node.
    code, r = call('POST', f"/executors/{node['id']}/rent", body=body, timeout=180, retries=2,
                   headers={'Idempotency-Key': str(uuid.uuid4())})
    if code != 200:
        die(f'rent -> {code} (run `pods` to be sure nothing was rented)', r)
    pod = (r.get('pod_id') or r.get('id') or (r.get('pod') or {}).get('id')) if isinstance(r, dict) else None
    for _ in range(12):
        if pod:
            break
        time.sleep(5)
        c3, pods = call('GET', '/pods')
        pod = next((p['id'] for p in (pods if isinstance(pods, list) else []) if p.get('pod_name') == name), None)
    if not pod:
        die(f'rented, but the pod id was not found. Run `pods` now and delete pod "{name}" when done.', r)
    removal = (t_rent + dt.timedelta(minutes=a.minutes)).strftime('%Y-%m-%dT%H:%M:%SZ')
    code, s = call('POST', f'/pods/{pod}/schedule-removal', body={'removal_scheduled_at': removal}, retries=2)
    print(f'RENTED    pod {pod} ({name})')
    if code == 200:
        print(f'removal   scheduled at {removal} (runs on Lium even if this session stops)')
    else:
        print(f'WARNING   removal not scheduled ({code}): {str(s)[:300]}\n'
              f'          the {hours} h termination still applies; delete the pod yourself when done')
    print(f'next      python3 {os.path.relpath(__file__)} watch {pod} --out out/wan22')


def fetch_log(pod, tail):
    q = urllib.parse.urlencode({'tail': tail, 'follow': 'false'})
    return call('GET', f'/pods/{pod}/logs?{q}', timeout=300, text=True)


def cmd_logs(a):
    code, s = fetch_log(a.pod, a.tail)
    if code != 200:
        die(f'logs -> {code}', s)
    if a.out:
        open(a.out, 'w').write(s)
        print(f'{len(s)} chars -> {a.out}')
    else:
        print(s[-4000:])


def delete(pod):
    code, r = call('DELETE', f'/pods/{pod}', retries=2)
    print('delete ->', code)
    time.sleep(3)
    c2, pods = call('GET', '/pods')
    left = [p for p in pods if p.get('id') == pod] if isinstance(pods, list) else None
    print('pod gone' if left == [] else f'CHECK: pod still listed: {left or pods}')
    return code == 200 and left == []


MARKS = re.compile(r'(TORCHOK|DLDONE|SETUPDONE|LOADED|GENTIME \d+|FILE \S+|JOBERROR|ALLDONE|RUNEXIT \d+)')


def cmd_watch(a):
    os.makedirs(a.out, exist_ok=True)
    logf = os.path.join(a.out, f'{a.pod}.log')
    deadline = time.time() + a.max_minutes * 60
    while True:
        c1, info = call('GET', f'/pods/{a.pod}')
        status = info.get('status') if isinstance(info, dict) else f'http {c1}'
        code, s = fetch_log(a.pod, a.tail)
        marks = MARKS.findall(s) if code == 200 else []
        if code == 200 and s.strip():
            open(logf, 'w').write(s)
        stamp = dt.datetime.now(dt.timezone.utc).strftime('%H:%M:%SZ')
        print(f'{stamp} status={status} last={marks[-1] if marks else "-"}', flush=True)
        if any(m.startswith(('ALLDONE', 'RUNEXIT')) for m in marks):
            break
        if isinstance(status, str) and 'FAIL' in status.upper():
            print('pod failed:', status)
            break
        if time.time() > deadline:
            print(f'--max-minutes {a.max_minutes} reached')
            break
        time.sleep(a.every)
    rc = 1
    if os.path.exists(logf):
        sys.path.insert(0, HERE)
        import decode_logs
        rc = decode_logs.main([logf, '--out', a.out])
    if a.keep:
        print('pod kept (--keep): delete it with rm')
    else:
        delete(a.pod)
    return rc


def cmd_rm(a):
    return 0 if delete(a.pod) else 1


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest='cmd', required=True)
    p = sub.add_parser('nodes', help='cheapest available GPUs (read-only)')
    p.add_argument('--min-vram', type=int, default=24)
    p.add_argument('--max-price', type=float, default=1.0)
    sub.add_parser('pods', help='your pods (read-only)')
    p = sub.add_parser('rent', help='dry run; with --yes rent, upload the job and schedule removal')
    p.add_argument('job')
    p.add_argument('--gpu', default='RTX4090', help='Lium GPU type, e.g. RTX4090, RTX3090, A6000')
    p.add_argument('--min-vram', type=float, help='GB; leave unset for the GPU type\'s normal size')
    p.add_argument('--min-download', type=int, default=500, help='Mbit/s; slow nodes made builds time out')
    p.add_argument('--max-price', type=float, default=0.60, help='USD per GPU-hour')
    p.add_argument('--minutes', type=int, default=60, help='removal this long after the rent request')
    p.add_argument('--max-cost', type=float, default=1.00, help='refuse if price x minutes is above this')
    p.add_argument('--image', help='base Docker image (default: the node\'s pre-pulled PyTorch image)')
    p.add_argument('--ssh-key', help='public key file (default: a throwaway key in ~/.cache/wan22)')
    p.add_argument('--yes', action='store_true', help='really rent (costs money)')
    p = sub.add_parser('watch', help='poll the log, rebuild files at ALLDONE, delete the pod')
    p.add_argument('pod')
    p.add_argument('--out', required=True)
    p.add_argument('--every', type=int, default=60)
    p.add_argument('--tail', type=int, default=200000)
    p.add_argument('--max-minutes', type=int, default=90)
    p.add_argument('--keep', action='store_true')
    p = sub.add_parser('logs', help='save the pod log')
    p.add_argument('pod')
    p.add_argument('--out')
    p.add_argument('--tail', type=int, default=200000)
    p = sub.add_parser('rm', help='delete a pod and check it is gone')
    p.add_argument('pod')
    a = ap.parse_args()
    return {'nodes': cmd_nodes, 'pods': cmd_pods, 'rent': cmd_rent, 'watch': cmd_watch,
            'logs': cmd_logs, 'rm': cmd_rm}[a.cmd](a) or 0


if __name__ == '__main__':
    sys.exit(main())
