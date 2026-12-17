# Image chhota rakhne ke liye: Alpine runtime + static ffmpeg / ffprobe + static Shaka Packager.
# Debian ka apt ffmpeg saikdon MB ki libraries (X11, audio, GPU drivers) laata tha jo yahan kabhi use nahi hoti.

# =========================================================
# Stage 1: Build (tests CI workflow me chalte hain, yahan nahi)
# =========================================================
FROM oven/bun:1-debian AS builder

WORKDIR /app

# Dependencies install (lockfile ke bilkul hisaab se)
COPY package.json bun.lock ./
RUN bun install --frozen-lockfile

# App ka source code copy
COPY . .

# TypeScript + saari dependencies ek bundle (./dist) me - runtime ko node_modules nahi chahiye
RUN bun run build


# =========================================================
# Stage 2: Binaries download (runtime me sirf binaries jaati hain)
# =========================================================
FROM alpine:3.21 AS tools

ARG TARGETARCH
ARG SHAKA_VERSION=3.9.3

# Shaka Packager (HLS / DASH chunks) - release binary static hai, Alpine pe chalti hai
RUN case "${TARGETARCH:-amd64}" in arm64) PACKAGER_ARCH=arm64 ;; *) PACKAGER_ARCH=x64 ;; esac \
    && wget -qO /packager \
        "https://github.com/shaka-project/shaka-packager/releases/download/v${SHAKA_VERSION}/packager-linux-${PACKAGER_ARCH}" \
    && chmod 755 /packager

# Infisical CLI (entrypoint isse prod secrets laata hai)
RUN wget -qO- https://artifacts-cli.infisical.com/setup.apk.sh | sh \
    && apk add --no-cache infisical \
    && cp "$(command -v infisical)" /infisical


# Static ffmpeg + ffprobe (libx264 + aac + filters; multi-arch image)
FROM mwader/static-ffmpeg:7.1 AS ffmpeg


# =========================================================
# Stage 3: Chhota runtime image (Alpine)
# =========================================================
FROM oven/bun:1-alpine AS runner

WORKDIR /app

COPY --from=ffmpeg /ffmpeg /ffprobe /usr/local/bin/
COPY --from=tools /packager /infisical /usr/local/bin/

# Check ki tools sach me chal rahe hain (warna build yahin fail)
RUN ffmpeg -version >/dev/null && ffprobe -version >/dev/null \
    && packager --version && infisical --version && bun --version

# Builder se SIRF dist bundle aur package.json - source code nahi
COPY --from=builder /app/dist ./dist
COPY --from=builder /app/package.json ./package.json
COPY --chmod=755 entrypoint.sh /app/entrypoint.sh

# Environment variables (INNGEST_DEV=0 = asli Inngest cloud, dev server nahi)
ENV NODE_ENV=production
ENV INNGEST_DEV=0

EXPOSE 5010

# Container health check (har 30 second /health). curl ki jagah busybox wget (Alpine me pehle se).
HEALTHCHECK --interval=30s --timeout=5s --retries=3 --start-period=10s \
    CMD wget -qO /dev/null http://localhost:5010/health || exit 1

# Infisical creds hon to secrets lao, phir compiled bundle chalao
ENTRYPOINT ["/app/entrypoint.sh"]
CMD ["bun", "run", "start"]
