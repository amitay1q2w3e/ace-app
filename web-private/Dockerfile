FROM python:3.12-slim

# ffmpeg for merge/remux; yt-dlp installed via pip (update by rebuilding).
RUN apt-get update \
 && apt-get install -y --no-install-recommends ffmpeg ca-certificates \
 && rm -rf /var/lib/apt/lists/* \
 && pip install --no-cache-dir --upgrade yt-dlp \
 && useradd --create-home --uid 10001 ace \
 && mkdir -p /data/downloads \
 && chown -R ace:ace /data

WORKDIR /app
COPY server.py ./
COPY static ./static

USER ace
ENV ACE_HOST=0.0.0.0 \
    ACE_PORT=8765 \
    ACE_DOWNLOAD_DIR=/data/downloads \
    PYTHONUNBUFFERED=1
EXPOSE 8765
VOLUME ["/data/downloads"]
HEALTHCHECK --interval=30s --timeout=5s --retries=3 \
  CMD python3 -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8765/healthz', timeout=4)"
CMD ["python3", "server.py"]
