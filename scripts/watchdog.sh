#!/usr/bin/env bash
# ============================================================
# watchdog.sh — cron health probe for the BBPS container (Phase 0)
#
# Install (EC2) — systemd timer, NOT cron (AL2023 minimal ships no crontab,
# and installing cronie needs dnf which is banned while apps run — CONTEXT §6):
#   unit sources: Microservices/systemd/ → /etc/systemd/system/ on the box
#   sudo systemctl daemon-reload && sudo systemctl enable --now bbps-watchdog.timer
#   (installed 2026-12-26, runs as ec2-user, every 5 min)
#
# Behavior:
#   - curls /actuator/health (includes DB status via actuator aggregation)
#   - appends one line per check to <script-dir>/../logs/watchdog.log
#     (falls back to /var/log/watchdog.log when installed to /usr/local/bin)
#   - on failure: writes an ALERT line AND (optionally) hits $WATCHDOG_ALERT_URL
#     (set it in docker/.env or the environment — your SMS/webhook endpoint)
#   - exit code 1 on failure so cron mail / log monitoring notices
#
# Note: this complements, not replaces, docker's own HEALTHCHECK —
# this one survives container restarts and can ALERT, docker only gates deploys.
# ============================================================
set -uo pipefail

HEALTH_URL="${WATCHDOG_HEALTH_URL:-http://127.0.0.1:8080/actuator/health}"
LOG_DIR="$(cd "$(dirname "$0")/../logs" 2>/dev/null && pwd || echo /var/log)"
LOG_FILE="$LOG_DIR/watchdog.log"
ALERT_URL="${WATCHDOG_ALERT_URL:-}"
# substring that proves "app up": actuator says "status":"UP"; AEPS has no
# actuator, its /api/pid/options answers with the rdPorts config (set
# WATCHDOG_MATCH='"rdPorts"' for AEPS — see systemd/aeps-watchdog.service)
MATCH="${WATCHDOG_MATCH:-\"status\":\"UP\"}"
STAMP="$(date '+%Y-%m-%d %H:%M:%S')"

body="$(curl -fsS --max-time 10 "$HEALTH_URL" 2>/dev/null || true)"

if [[ -n "$body" ]] && echo "$body" | grep -q "$MATCH"; then
    echo "$STAMP OK  $HEALTH_URL" >> "$LOG_FILE"
    exit 0
fi

echo "$STAMP ALERT down-or-degraded: $HEALTH_URL body='${body:-<none>}'" >> "$LOG_FILE"

if [[ -n "$ALERT_URL" ]]; then
    # keep it tiny and safe — no shell interpolation of the body into the payload
    curl -fsS --max-time 10 -X POST -H 'Content-Type: application/json' \
         -d "{\"source\":\"bbps-watchdog\",\"status\":\"DOWN\",\"at\":\"$STAMP\"}" \
         "$ALERT_URL" >/dev/null 2>&1 || true
fi

exit 1
