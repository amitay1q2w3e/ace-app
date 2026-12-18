#!/usr/bin/env bash
# Makes the delivery files from a Remotion render: builds and masters the sound, then muxes it in.
#   ./finish.sh [render.mp4] [name]        defaults: out/promo.mp4, ace-promo
# Writes:
#   out/<name>.mp4         H.264 re-encoded to TV range with BT.709 tags (CRF 20) + AAC 256 kb/s.
#                          This is the version sent to Telegram (under the bot's 50 MB limit).
#   out/<name>-master.mp4  the render's own video stream, untouched (CRF 18, full range) + AAC 320 kb/s.
# Needs ffmpeg, python3 with numpy and scipy.
set -euo pipefail
cd "$(dirname "$0")"
SRC=${1:-out/promo.mp4}
NAME=${2:-ace-promo}
[ -f "$SRC" ] || { echo "no render at $SRC: run 'node render.mjs' first"; exit 1; }
mkdir -p out
python3 sound/build_audio.py
python3 sound/master.py
ffmpeg -hide_banner -loglevel error -y -i "$SRC" -i sound/master.wav -map 0:v:0 -map 1:a:0 \
  -vf "scale=in_range=full:out_range=tv:flags=accurate_rnd+full_chroma_int,format=yuv420p" \
  -c:v libx264 -preset slow -tune film -crf 20 -profile:v high -level 4.1 \
  -x264-params "colorprim=bt709:transfer=bt709:colormatrix=bt709" \
  -color_range tv -colorspace bt709 -color_primaries bt709 -color_trc bt709 \
  -c:a aac -b:a 256k -ar 48000 -ac 2 -metadata:s:a:0 language=eng -movflags +faststart "out/$NAME.mp4"
ffmpeg -hide_banner -loglevel error -y -i "$SRC" -i sound/master.wav -map 0:v:0 -map 1:a:0 \
  -c:v copy -c:a aac -b:a 320k -ar 48000 -ac 2 -movflags +faststart "out/$NAME-master.mp4"
for f in "out/$NAME.mp4" "out/$NAME-master.mp4"; do
  echo "$f: $(stat -c %s "$f") bytes, sound: $(ffmpeg -hide_banner -nostats -i "$f" -map 0:a:0 -af ebur128=peak=true:framelog=quiet -f null - 2>&1 \
    | awk '/I:/{i=$2} /Peak:/{p=$2} END{print i " LUFS, true peak " p " dBTP"}')"
done
