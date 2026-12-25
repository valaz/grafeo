# Build frontend natively on the GitHub runner architecture
FROM --platform=$BUILDPLATFORM node:22-alpine AS builder

WORKDIR /app

COPY package.json yarn.lock ./

RUN yarn install --frozen-lockfile

COPY . .

RUN yarn build

# Runtime image for the requested target architecture.
# Official nginx unprivileged variant: same nginx 1.30.9 / Alpine 3.24 base as
# nginx:stable-alpine, but the master process runs as the image's nginx
# identity (uid/gid 101) instead of root. PID and temp paths live under /tmp,
# access/error logs are symlinked to stdout/stderr, and the entrypoint scripts
# degrade gracefully without root. Listens on 8080 (unprivileged range).
FROM nginx/nginx-unprivileged:stable-alpine

# The base image declares USER 101, which would also apply to the RUN below;
# apk needs root to write its transaction log, so build as root here and
# switch back to the unprivileged identity after the COPY steps.
USER 0:0

# Security refresh of OS packages inherited from the base image
# (Alpine 3.24, busybox 1.37.0-r31 / zlib 1.3.2-r1):
#   - busybox, busybox-binsh, ssl_client r31 -> r35 fixes CVE-2026-124747,
#     CVE-2026-140044, CVE-2026-38754 (HIGH) and CVE-2026-38753, CVE-2026-38755 (MEDIUM)
#   - zlib 1.3.2-r1 -> 1.4-r0 fixes CVE-2026-4738 (MEDIUM)
# Fixed versions verified in the Alpine v3.24 main repository.
RUN apk add --no-cache --upgrade busybox busybox-binsh ssl_client zlib

COPY --from=builder /app/build /usr/share/nginx/html
COPY ./conf/default.conf /etc/nginx/conf.d/default.conf

# Run the nginx master process as the image's unprivileged nginx identity
# (uid/gid 101, provided by the base image; no named account needed)
USER 101:101

EXPOSE 8080

CMD ["nginx", "-g", "daemon off;"]

# Verify nginx actually serves HTTP (not PID-1 liveness). BusyBox wget ships in
# the nginx-unprivileged alpine base; it runs as the container user (101) and
# writes nothing. GET / resolves via try_files to index.html and returns 200.
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
  CMD wget -q -O /dev/null http://127.0.0.1:8080/ || exit 1
