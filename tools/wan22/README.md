# WAN 2.2 tool: image-to-video on a rented GPU

This tool takes a still frame and a short motion prompt and makes 2 to 3 second video clips.
It uses **Wan 2.2 TI2V-5B**: Apache 2.0 code and weights, from [Wan-Video/Wan2.2](https://github.com/Wan-Video/Wan2.2), with weights at `Wan-AI/Wan2.2-TI2V-5B-Diffusers`.
It runs on a pay-per-second GPU from [Lium](https://lium.io).
The clips come back through the pod log, so you need no SSH and no file host.

| File | What it does |
|---|---|
| `lium.py` | Lists GPUs. Does a dry run, then rents (`--yes`). Schedules auto-removal. Watches the log, rebuilds the files and deletes the pod. Uses only the Python standard library. |
| `decode_logs.py` | Rebuilds the files printed into a log as base64 (`FILE`/`B64`/`END` lines) and checks size and SHA-256. Handles SSE, JSON-wrapped and partial logs. |
| `job/setup.sh` | Runs inside the pod: installs the packages, downloads the weights (34 GB, no token needed), runs the shots, then stays idle. |
| `job/run_shots.py` | Runs inside the pod: makes one mp4 per shot from `shots.json` and prints it into the log. Stops at the first error. |
| `job/shots.json` | The job: start image, size, frame count, prompts. The example animates the Ace icon (`job/ref.webp`). |

## Quick start (Claude Code session)
1. **Key.** Save the Lium API key as a **network secret for `lium.io`** in the environment settings. The proxy then adds it.
   On your own machine, `export LIUM_API_KEY=...` instead.
   Never put the key in a file, a commit or the chat.
2. **Job.** Put your start frame(s) in `job/` (WebP, 704x1280 or 1280x704) and edit `job/shots.json`.
3. `python3 tools/wan22/lium.py nodes` lists GPU prices. Read-only.
4. `python3 tools/wan22/lium.py rent tools/wan22/job` is a **dry run**. It shows the node, the price per hour and the most the run can cost. It rents nothing.
5. **Ask the owner.** Renting costs money. With the OK, run the same command with `--yes`. It prints the pod id and schedules removal 60 minutes after the rent request.
6. `python3 tools/wan22/lium.py watch <pod_id> --out out/wan22` polls every minute.
   At `ALLDONE` it saves the clips to `out/wan22/` and deletes the pod.
7. `python3 tools/wan22/lium.py pods` must say `no pods`.

## `shots.json`
| Field | Default | Meaning |
|---|---|---|
| `image` | none | Start frame in `job/`. A shot can set its own `image`. |
| `width`, `height` | 704, 1280 | 704x1280 (vertical) or 1280x704 (horizontal). |
| `frames` | 49 | Must be 4k+1. 49 frames is 2 s and 81 frames is 3.4 s at 24 fps. A shot can set its own. |
| `steps`, `guidance`, `seed` | 25, 5.0, 100 | Shot *k* uses seed `seed + k`. |
| `chain` | false | `true`: each shot starts from the previous shot's last frame. |
| `style`, `negative` | "" | `style` goes in front of every prompt. `negative` is the negative prompt. |
| `shots` | (required) | A list of prompts, or `{"prompt", "image", "frames"}` objects. |

## Rules learned from real runs (Dec 2026)
- **Billing starts at the rent request**, not when the pod shows RUNNING. The Docker build and the image pull are paid. Removal is timed from the request.
- **Cap per task: 1.00 USD.** `--max-cost` refuses anything above that.
  The pod is deleted as soon as the files are out. Removal is also scheduled on Lium, so it runs even if the session dies.
- **Image build limit is about 20 min.** One node pulled a 7.7 GB base at 0.4 MB/s and timed out. Another build took 48 min.
  So the script uses the node's **pre-pulled** PyTorch image and only nodes with `--min-download 500` Mbit/s or more.
- **The weights are 34 GB per pod.** That takes about 10 min on a fast node. Hugging Face throttling once made it 28 min. So make **every shot in one rental**.
  A Lium volume does not help: reading it is billed as egress, about 3 USD per run.
- **Out of memory:** the VAE decode failed on a 48 GB card without tiling.
  So `run_shots.py` always turns on VAE tiling, and turns on CPU offload under 60 GB.
- **Stop on the first error.** The job prints `JOBERROR` and `ALLDONE`, and `watch` deletes the pod instead of paying for a stuck job.
- **The look drifts.** Chained shots drift after about 9 s. Separate 2 s shots, each from a clean start frame, hold a character better. Check every clip by eye.
- **No audio, no lip sync.** Use it on non-talking beats. The clip's first frame is your frame, so the cut in is seamless. Hard-cut out.
- **Small build context.** POST bodies over 64 KB failed through a proxy once, so keep `job/` under about 60 KB. A WebP start frame is 30 to 60 KB.
  The tar is written as USTAR, because a PAX header made a rent fail.

Measured costs:

| Run | GPU | Billed |
|---|---|---|
| 6 chained 3.4 s shots, 704x1280 | RTX A6000 at 0.42/h | 60 min, 0.42 USD |
| 6 separate beats, with CPU offload | RTX 4090 at 0.35/h | 89 min, 0.52 USD |
| Failed: VAE ran out of memory | A6000 | 0.30 USD |
| Failed: 48 min build | A6000 | 0.42 USD |

## Which model fits
| Model | GPU memory | Fit |
|---|---|---|
| TI2V-5B (text + image to video, 720p, 24 fps) | 24 GB with offload, 48 GB without | RTX 4090, RTX 3090 or A6000 at 0.15 to 0.45 USD/h |
| I2V-A14B / T2V-A14B | 80 GB or more | A100/H100 class. About 120 GB of weights. |
| Animate-14B, S2V-14B (pose-driven, speech-driven) | 80 GB or more | Later |

## Using it in a video project
Keep your own 3D scene, such as Remotion or three.js, as the source of truth for timing, camera and design. Use Wan only as a motion pass on chosen beats:
1. Render the beat's key frame with no captions.
2. Run Wan image-to-video from that frame.
3. Retime the clip to the project's fps with ffmpeg `minterpolate` or a frame blend.
4. Cut it in. Captions, SFX and music stay in your own mix.

## Status
| Part | Test |
|---|---|
| `lium.py` `nodes`, `pods`, rent dry run, build-context upload | Run live on 2026-12-18 |
| `lium.py` `rent --yes`, `watch`, `rm` | Not run with this script yet. They follow the API spec at `https://lium.io/api/openapi.json`. Watch the first real run. |
| `run_shots.py` | Tested with a stub pipeline: modes, mp4 output, log round trip, error path. Its model calls match the scripts that ran on real GPUs. |

Lium is a third-party service. Check its current prices and terms.
