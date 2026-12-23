# Build frontend natively on the GitHub runner architecture
FROM --platform=$BUILDPLATFORM node:22-alpine AS builder

WORKDIR /app

COPY package.json yarn.lock ./

RUN yarn install --frozen-lockfile

COPY . .

RUN yarn build

# Runtime image for the requested target architecture
FROM nginx:stable-alpine

# Security refresh of OS packages inherited from the nginx:stable-alpine base
# (Alpine 3.24, busybox 1.37.0-r31 / zlib 1.3.2-r1):
#   - busybox, busybox-binsh, ssl_client r31 -> r35 fixes CVE-2026-124747,
#     CVE-2026-140044, CVE-2026-38754 (HIGH) and CVE-2026-38753, CVE-2026-38755 (MEDIUM)
#   - zlib 1.3.2-r1 -> 1.4-r0 fixes CVE-2026-4738 (MEDIUM)
# Fixed versions verified in the Alpine v3.24 main repository.
RUN apk add --no-cache --upgrade busybox busybox-binsh ssl_client zlib

COPY --from=builder /app/build /usr/share/nginx/html
COPY ./conf/default.conf /etc/nginx/conf.d/default.conf

EXPOSE 80

CMD ["nginx", "-g", "daemon off;"]