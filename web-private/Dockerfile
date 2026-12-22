FROM python:3.12-slim

# ffmpeg merge/remux+MP3, aria2c 8-connection direct downloads,
# Deno JS runtime for yt-dlp YouTube extraction. Update = rebuild.
# TARGETARCH: arm64 on the AWS Graviton server, amd64 elsewhere.
ARG TARGETARCH
RUN apt-get update \
 && apt-get install -y --no-install-recommends ffmpeg aria2 ca-certificates curl unzip \
 && rm -rf /var/lib/apt/lists/* \
 && case "$TARGETARCH" in \
      arm64) DENO_ARCH=aarch64 ;; \
      amd64) DENO_ARCH=x86_64 ;; \
      *) echo "unsupported arch $TARGETARCH" && exit 1 ;; \
    esac \
 && curl -fsSL -o /tmp/deno.zip \
      "https://github.com/denoland/deno/releases/latest/download/deno-${DENO_ARCH}-unknown-linux-gnu.zip" \
 && unzip -o /tmp/deno.zip -d /usr/local/bin && rm /tmp/deno.zip \
 && chmod +x /usr/local/bin/deno && deno --version \
 && pip install --no-cache-dir --upgrade "yt-dlp[default]" \
 && ffmpeg -version | head -1 && aria2c --version | head -1 \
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
