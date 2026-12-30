# ============================================================
# aeps.Dockerfile — Phase 0b: COPY-only image build for AEPS
#
# Same pattern as bbps.Dockerfile (D9): the jar is built elsewhere (here:
# the deployed jar is staged from the EC2 by the operator), the t3.micro
# never runs a Maven build. Runtime JDK = Amazon Corretto 17 on AL2023 —
# identical to the host and the BBPS image (D8).
#
# Healthcheck = GET /api/pid/options — VERIFIED fully local
# (PidController.java:78-87 returns static wadh/RD-port config; no PaySprint
# call, no PID/OTP), so the probe never touches upstream staging.
# ============================================================
FROM amazoncorretto:17-al2023-jdk
WORKDIR /app

# staged by the operator (scp from the EC2 host, md5-verified) — git-ignored
COPY app/AepsApplication-0.0.1-SNAPSHOT.jar /app/app.jar

EXPOSE 8081

HEALTHCHECK --interval=15s --timeout=5s --start-period=120s --retries=3 \
  CMD curl -fsS http://localhost:8081/api/pid/options || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
