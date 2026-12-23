FROM maven:3.8.5-openjdk-17-slim AS MAVEN_BUILD
COPY pom.xml /build/
COPY src /build/src/
WORKDIR /build/
RUN mvn package -DskipTests

FROM eclipse-temurin:17-jre
# Apply Ubuntu 26.04 point updates for OS packages with published security
# fixes (CVE-2026-136270: libc6/libc-bin/locales/libc-gconv-modules-extra
# 2.43-2ubuntu2.7 -> .8; CVE-2026-150246: passwd/login.defs
# 1:4.17.4-2ubuntu3 -> .2). Targeted upgrade; no other package versions change.
RUN apt-get update \
 && apt-get install -y --only-upgrade \
      libc6 \
      libc-bin \
      locales \
      login.defs \
      libc-gconv-modules-extra \
 && rm -rf /var/lib/apt/lists/* \
 && rm -f /usr/bin/pebble
# Remove Canonical Pebble (/usr/bin/pebble) shipped by the ubuntu:26.04 base
# layer (Rockcraft-built Docker Hub image). It is not APT-managed, not the
# entrypoint of this image (java -jar /app.jar), and nothing in the
# application references it. It carries Go stdlib v1.27.3 findings
# (CVE-2026-97044/97048/97049/97050/97053 HIGH + 2 MEDIUM).
COPY --from=MAVEN_BUILD /build/target/*.jar app.jar
ENTRYPOINT ["java","-jar", "/app.jar"]
