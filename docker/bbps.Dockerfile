# ============================================================
# bbps.Dockerfile — Phase 0, Option A (D9): COPY-only image build
#
# WHY no Maven stage: the EC2 is a t3.micro (913 MB). An in-container
# Spring Boot build needs ~1 GB and would freeze the box (2026-12-26
# incident). The jar is built on the Windows machine instead; deploy.sh
# stages it into docker/app/ before `docker compose build`.
#
# Runtime JDK = Amazon Corretto 17 on AL2023 — identical to the EC2 host
# and the AEPS app (D8). The image ships bash + curl-minimal already
# (verified via docker-library repo-info), so no package installs here.
# ============================================================
FROM amazoncorretto:17-al2023-jdk
WORKDIR /app

# staged by scripts/deploy.sh build from the read-only
# BBPS_UPDATED/BBPS-BACKEND/target/ (jar name fixed; update here if the
# pom version ever changes)
COPY app/billavenue-integration.jar /app/app.jar

EXPOSE 8080

# /actuator/health includes DB status: healthy == app up AND postgres reachable
HEALTHCHECK --interval=15s --timeout=5s --start-period=120s --retries=3 \
  CMD curl -fsS http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
