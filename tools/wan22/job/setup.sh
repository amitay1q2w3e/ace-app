#!/bin/bash
# Container entry point (the Dockerfile's CMD). Runs on the rented GPU.
# Installs the Python packages, downloads the public Wan 2.2 weights from
# Hugging Face (about 34 GB, no token needed), runs the shots, then idles so
# the log stays readable until the watcher deletes the pod.
set -x
export PYTHONUNBUFFERED=1 PIP_BREAK_SYSTEM_PACKAGES=1 PIP_ROOT_USER_ACTION=ignore HF_HUB_ENABLE_HF_TRANSFER=1
nvidia-smi; python3 --version
MODEL=$(python3 -c "import json;print(json.load(open('/job/shots.json')).get('model','Wan-AI/Wan2.2-TI2V-5B-Diffusers'))")
python3 -m pip install -q "diffusers>=0.35" "transformers>=4.49,<5" accelerate ftfy sentencepiece \
  imageio imageio-ffmpeg hf_transfer huggingface_hub pillow numpy
python3 -c "import torch,diffusers;print('TORCHOK',torch.__version__,torch.cuda.is_available(),diffusers.__version__)"
python3 -c "from huggingface_hub import snapshot_download;import time,sys;t=time.time();snapshot_download(sys.argv[1]);print('DLDONE',round(time.time()-t))" "$MODEL"
echo SETUPDONE
python3 /job/run_shots.py
echo RUNEXIT $?
# Stay up: if the container exited, the job could start again and bill again.
sleep infinity
