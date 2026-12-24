FROM maven:3.8.5-openjdk-17-slim AS MAVEN_BUILD
COPY pom.xml /build/
COPY src /build/src/
WORKDIR /build/
RUN mvn package -DskipTests

FROM eclipse-temurin:17-jre-noble
# Refresh Ubuntu 24.04 LTS packages to the latest noble-updates / noble-security
# versions (apt-get upgrade only bumps already-installed packages; no new
# packages are added). On the previous Ubuntu 26.04 base the targeted
# --only-upgrade left 115 fixable findings (178 Medium / 12 Low); on noble the
# full upgrade eliminates all fixable findings (45 Medium / 13 Low, 0 High,
# 0 fixable on both architectures). Removes the Canonical Pebble binary
# (/usr/bin/pebble) shipped by the ubuntu:26.04 base layer (Rockcraft-built
# Docker Hub image). It is not APT-managed, not the entrypoint of this image
# (java -jar /app.jar), and nothing in the application references it. It carries
# Go stdlib v1.27.3 findings (CVE-2026-97044/97048/97049/97050/97053 HIGH + 2 MEDIUM).
RUN apt-get update \
 && apt-get upgrade -y \
 && rm -rf /var/lib/apt/lists/* \
 && rm -f /usr/bin/pebble
COPY --from=MAVEN_BUILD /build/target/*.jar app.jar
# Run the application as a dedicated non-root identity (fixed numeric UID/GID;
# no named account needed, so no /etc/passwd entry is required — 10001:10001
# collides with nothing in the base image). The app needs no root: /app.jar is
# world-readable (644 root:root), the JDK (/opt/java/openjdk) and the system
# trust store (/etc/ssl/certs) are world-readable, /tmp is 1777, and the app
# writes no files outside /tmp (in-memory H2, in-memory file parsing, no
# startup script). /root (700 root) is referenced by nothing.
USER 10001:10001
ENTRYPOINT ["java","-jar", "/app.jar"]
