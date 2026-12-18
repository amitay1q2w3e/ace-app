"""Wan 2.2 TI2V-5B image-to-video on a rented GPU. Runs inside the pod.

Reads /job/shots.json, makes one short mp4 per shot, and prints every mp4 into
the container log as base64 (FILE / B64 / END lines) so it can be fetched with
the log API and rebuilt by decode_logs.py. No SSH and no uploads are needed.

Two modes:
  chain=false  every shot starts from its own image (default image: "image").
               Holds the character best. Use 2-3 s shots.
  chain=true   each shot starts from the last frame of the previous one.
               Gives one continuous take, but drifts after about 9 s.

On the first error it prints the traceback and ALLDONE, so the watcher deletes
the pod right away instead of paying for a stuck job.
"""
import base64
import hashlib
import json
import os
import time
import traceback

JOB = os.environ.get('JOB_DIR', '/job')
t0 = time.time()


def log(*a):
    print(*a, flush=True)


def out(path):
    b = open(path, 'rb').read()
    n = os.path.basename(path)
    log('FILE', n, len(b), hashlib.sha256(b).hexdigest())
    s = base64.b64encode(b).decode()
    for i in range(0, len(s), 3000):
        log(f'B64 {n} {i // 3000} {s[i:i + 3000]}')
    log('END', n)


try:
    cfg = json.load(open(os.path.join(JOB, 'shots.json')))
    import numpy as np
    import torch
    import imageio
    from PIL import Image
    from diffusers import AutoencoderKLWan, WanImageToVideoPipeline

    mid = cfg.get('model', 'Wan-AI/Wan2.2-TI2V-5B-Diffusers')
    W, H = int(cfg.get('width', 704)), int(cfg.get('height', 1280))
    frames = int(cfg.get('frames', 49))      # 4k+1; 49 = 2 s, 81 = 3.4 s at 24 fps
    fps = int(cfg.get('fps', 24))
    steps = int(cfg.get('steps', 25))
    guidance = float(cfg.get('guidance', 5.0))
    seed = int(cfg.get('seed', 100))
    style = cfg.get('style', '')
    neg = cfg.get('negative', '')
    chain = bool(cfg.get('chain', False))

    vae = AutoencoderKLWan.from_pretrained(mid, subfolder='vae', torch_dtype=torch.float32)
    pipe = WanImageToVideoPipeline.from_pretrained(mid, vae=vae, torch_dtype=torch.bfloat16)
    gb = torch.cuda.get_device_properties(0).total_memory / 1e9
    # Lesson from a failed run: the VAE decode ran out of memory on a 48 GB card.
    # So: CPU offload below 60 GB, and VAE tiling always.
    if gb < 60:
        pipe.enable_model_cpu_offload()
    else:
        pipe.to('cuda')
    try:
        pipe.vae.enable_tiling()
    except Exception as e:  # older diffusers
        log('no vae tiling:', e)
    log('LOADED', round(time.time() - t0), 'gpu_gb', round(gb))

    def load(name):
        return Image.open(os.path.join(JOB, name)).convert('RGB').resize((W, H), Image.LANCZOS)

    img = load(cfg['image']) if cfg.get('image') else None
    for k, shot in enumerate(cfg['shots'], 1):
        if isinstance(shot, str):
            shot = {'prompt': shot}
        if shot.get('image'):
            img = load(shot['image'])
        elif not chain and cfg.get('image'):
            img = load(cfg['image'])
        if img is None:
            raise ValueError(f'shot {k}: no start image (set "image")')
        t1 = time.time()
        fr = pipe(image=img, prompt=style + shot['prompt'], negative_prompt=neg,
                  height=H, width=W, num_frames=int(shot.get('frames', frames)),
                  guidance_scale=guidance, num_inference_steps=steps,
                  generator=torch.Generator('cuda').manual_seed(seed + k),
                  output_type='np').frames[0]
        fr = (np.clip(fr, 0, 1) * 255).astype('uint8')
        log('GENTIME', k, round(time.time() - t1), 'peak_vram_gb',
            round(torch.cuda.max_memory_allocated() / 1e9, 1))
        fn = os.path.join(JOB, f'shot{k:02d}.mp4')
        imageio.mimwrite(fn, list(fr), fps=fps, codec='libx264', macro_block_size=1,
                         pixelformat='yuv420p', output_params=['-crf', '28', '-preset', 'slow'])
        out(fn)
        if chain:
            img = Image.fromarray(fr[-1])
except Exception:
    traceback.print_exc()
    log('JOBERROR')
log('ALLDONE', round(time.time() - t0))
