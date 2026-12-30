#!/usr/bin/env bash
# ============================================================
# Phase 0 BBPS deploy script — run ON the EC2 (AL2023) as ec2-user
# (prefix with sudo if your docker group isn't active yet)
#
#   deploy.sh build [bbps|aeps]        build the image (COPY-only; default bbps)
#   deploy.sh up [svc] [--takeover]    start container (ABORTS if :PORT is held
#                          by the legacy jar — nothing is killed without the
#                          explicit --takeover flag)
#   deploy.sh up aeps --takeover  stop the legacy jar (recording how to restart
#                          it), start the container, wait for health, verify
#   deploy.sh status [svc]  container state + health endpoint
#   deploy.sh logs [svc]    tail container logs
#   deploy.sh rollback [svc] stop THE container + restart its recorded legacy
#                          jar (the other service keeps running)
# ============================================================
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
COMPOSE_DIR="$HERE/../docker"
HEALTH_TIMEOUT=180   # seconds: first boot runs Flyway + JPA validate
# per-service values (PORT, HEALTH_URL, LEGACY_MARKER, jar paths) are resolved
# right after argument parsing — see the SERVICE CONFIG block below

cd "$COMPOSE_DIR"

die()  { echo "ERROR: $*" >&2; exit 1; }
step() { echo "==> $*"; }

require_env() {
    [[ -f .env ]] || die "docker/.env missing. Run:  cp .env.example .env  and fill every REPLACE_ME."
    if grep -q "REPLACE_ME" .env; then
        die "docker/.env still contains REPLACE_ME placeholders — fill them first."
    fi
}

port_holder() {
    # PID listening on :8080, empty if free (AL2023: ss from iproute)
    local pid
    pid="$(ss -ltnp 2>/dev/null | awk -v p=":$PORT " 'index($0,p){match($0,/pid=([0-9]+)/,m); print m[1]}' | head -1 || true)"
    echo "$pid"
}

wait_healthy() {
    local waited=0 status
    step "waiting up to ${HEALTH_TIMEOUT}s for container health..."
    while (( waited < HEALTH_TIMEOUT )); do
        status="$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$SVC" 2>/dev/null || echo missing)"
        if [[ "$status" == "healthy" ]]; then
            step "container HEALTHY after ${waited}s"
            return 0
        fi
        if [[ "$status" == "exited" || "$status" == "missing" ]]; then
            docker logs --tail 40 "$SVC" 2>&1 || true
            die "container '$status' — see logs above"
        fi
        sleep 5; waited=$((waited + 5))
    done
    docker logs --tail 40 "$SVC" 2>&1 || true
    die "health gate timed out after ${HEALTH_TIMEOUT}s"
}

verify_http() {
    step "GET $HEALTH_URL"
    local body
    body="$(curl -fsS --max-time 10 "$HEALTH_URL" || true)"
    if [[ -z "$body" ]]; then
        die "health endpoint not answering"
    fi
    echo "$body"
    case "$SVC" in
        # actuator aggregates DB: "status":"UP" == app up AND postgres reachable
        bbps) echo "$body" | grep -q '"status":"UP"' && step "VERIFY OK — BBPS UP" || die "health reports not-UP" ;;
        # AEPS has no actuator: /api/pid/options answering with its rdPorts
        # config proves the servlet context is live (endpoint is fully local)
        aeps) echo "$body" | grep -q '"rdPorts"' && step "VERIFY OK — AEPS UP" || die "unexpected health body" ;;
    esac
}

cmd="${1:-help}"
shift || true

# --- arguments: optional service name (default bbps) + optional --takeover ---
SVC="bbps"
takeover=false
for a in "$@"; do
    case "$a" in
        --takeover) takeover=true ;;
        bbps|aeps)  SVC="$a" ;;
        *)          die "unknown argument: $a (expected: bbps|aeps|--takeover)" ;;
    esac
done

# --- SERVICE CONFIG (per service: port, health, rollback marker, jar paths) ---
case "$SVC" in
    bbps)
        PORT=8080
        HEALTH_URL="http://127.0.0.1:8080/actuator/health"
        LEGACY_MARKER="$COMPOSE_DIR/.legacy-bbps-cmd"
        JAR_STAGED="$COMPOSE_DIR/app/billavenue-integration.jar"
        JAR_DEV="$COMPOSE_DIR/../../BBPS_UPDATED/BBPS-BACKEND/target/billavenue-integration-1.0.0.jar"
        ;;
    aeps)
        PORT=8081
        HEALTH_URL="http://127.0.0.1:8081/api/pid/options"
        LEGACY_MARKER="$COMPOSE_DIR/.legacy-aeps-cmd"
        JAR_STAGED="$COMPOSE_DIR/app/AepsApplication-0.0.1-SNAPSHOT.jar"
        JAR_DEV=""   # no dev-side AEPS target (source tree read-only) — staged jar only
        ;;
    *) die "unknown service: $SVC" ;;
esac

case "$cmd" in
    build)
        require_env
        # Option A (D9): stage the prebuilt jar into the build context.
        # BBPS prefers the READ-ONLY dev path BBPS_UPDATED/.../target/ when it
        # exists (dev machine); on the EC2 a pre-staged docker/app jar (scp'd)
        # is accepted. AEPS has no dev path — always the staged jar.
        STAGED="$JAR_STAGED"
        if [[ -n "$JAR_DEV" && -f "$JAR_DEV" ]]; then
            mkdir -p "$COMPOSE_DIR/app"
            cp -f "$JAR_DEV" "$STAGED"
        elif [[ -f "$STAGED" ]]; then
            step "dev target not on this machine — using pre-staged docker/app jar"
        else
            die "jar not found: ${JAR_DEV:-<no dev path for $SVC>} and no pre-staged $STAGED"
        fi
        step "jar ready -> $(basename "$STAGED") ($(md5sum "$STAGED" | cut -d' ' -f1))"
        step "docker compose build $SVC (COPY-only — base image cached, then seconds)"
        docker compose build "$SVC"
        ;;

    up)
        require_env

        holder="$(port_holder)"
        if [[ -n "$holder" ]]; then
            # is it already our container?
            if docker ps --format '{{.Names}}' | grep -qx "$SVC"; then
                step "container $SVC already holds :$PORT — recreating with current image"
                docker compose up -d "$SVC"
                wait_healthy; verify_http; exit 0
            fi
            [[ "$takeover" == true ]] || die ":$PORT held by PID $holder (legacy jar). Re-run with --takeover to stop it, or stop it manually."
            # record EXACTLY how to bring it back (rollback). Never overwrite an
            # existing marker — a manually-written exact command beats ps args
            # (ps loses nohup/redirects).
            if [[ -f "$LEGACY_MARKER" ]]; then
                step "legacy marker already exists — keeping it: $LEGACY_MARKER"
            else
                ps -p "$holder" -o args= | sed 's/^/cd '"$(pwd)"' \&\& nohup /' > "$LEGACY_MARKER"
                step "legacy jar PID $holder recorded to $LEGACY_MARKER"
            fi
            step "stopping legacy jar PID $holder"
            kill "$holder"
            for _ in $(seq 1 20); do
                [[ -z "$(port_holder)" ]] && break
                sleep 1
            done
            [[ -z "$(port_holder)" ]] || die "PID $holder did not release :$PORT"
            step "port $PORT free"
        fi

        step "docker compose up -d $SVC"
        docker compose up -d "$SVC"
        wait_healthy
        verify_http
        step "DONE — rollback available anytime: deploy.sh rollback $SVC"
        ;;

    status)
        docker compose ps "$SVC" 2>/dev/null || true
        echo "--- health ($HEALTH_URL) ---"
        curl -fsS --max-time 5 "$HEALTH_URL" 2>/dev/null || echo "(not answering)"
        echo
        ;;

    logs)
        docker compose logs -f --tail 200 "$SVC"
        ;;

    rollback)
        step "docker compose stop $SVC (only this service — the other keeps running)"
        docker compose stop "$SVC" 2>/dev/null || true
        if [[ -f "$LEGACY_MARKER" ]]; then
            step "restarting legacy jar from $LEGACY_MARKER"
            bash -c "$(cat "$LEGACY_MARKER")" &
            sleep 5
            curl -fsS --max-time 10 "$HEALTH_URL" && step "legacy jar back UP" \
                || die "legacy jar restart recorded but health not answering — check the recorded command manually"
        else
            echo "NOTE: no recorded legacy command for $SVC. Start the old jar manually."
        fi
        ;;

    *)
        echo "usage: deploy.sh build|up|status|logs|rollback [bbps|aeps]  (up also takes --takeover)"
        exit 1
        ;;
esac
