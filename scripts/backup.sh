#!/usr/bin/env bash
# ============================================================
# backup.sh — nightly Postgres dump with retention (Phase 0: bbpsdb;
# Phase 0b adds aepsdb; Phase 1+ adds the remaining logical DBs)
#
# Install (EC2) — systemd timer, NOT cron (AL2023 minimal ships no crontab;
# installing cronie would need dnf, banned while apps run — CONTEXT §6):
#   unit sources: Microservices/systemd/ → /etc/systemd/system/ on the box
#   sudo systemctl enable --now bbps-backup.timer
#   (installed 2026-12-26, runs as ec2-user, daily 02:15 UTC, Persistent=true)
#
# Output:  Microservices/backups/<db>-YYYYmmdd-HHMMSS.sql.gz
# Retention: $RETENTION_DAYS (default 14) — older dumps pruned automatically.
# Off-box copy: set BACKUP_REMOTE (user@host:/path) — uses scp when set,
# so a lost EC2 never means a lost database. Wire to S3 later if preferred.
# ============================================================
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
BACKUP_DIR="$HERE/../backups"
RETENTION_DAYS="${RETENTION_DAYS:-14}"
BACKUP_REMOTE="${BACKUP_REMOTE:-}"          # e.g. backup@nas:/srv/pgbackups
STAMP="$(date '+%Y%m%d-%H%M%S')"
LOG="$BACKUP_DIR/backup.log"

# DB list grows with phases — keep one line per logical DB
DBS=("bbpsdb" "aepsdb")   # aepsdb added with Phase 0b (AEPS container 2026-12-26)

# .env carries the same credentials the container uses (read-only for us).
# Only the two DB keys are extracted — the file is NOT sourced, so values
# with spaces (like BBPS_LEGACY_START_CMD) can never break this script.
ENV_FILE="$HERE/../docker/.env"
if [[ -f "$ENV_FILE" ]]; then
    SPRING_DATASOURCE_USERNAME="$(grep -E '^SPRING_DATASOURCE_USERNAME=' "$ENV_FILE" | head -1 | cut -d= -f2- || true)"
    SPRING_DATASOURCE_PASSWORD="$(grep -E '^SPRING_DATASOURCE_PASSWORD=' "$ENV_FILE" | head -1 | cut -d= -f2- || true)"
fi
export PGPASSWORD="${SPRING_DATASOURCE_PASSWORD:-}"
PGUSER="${SPRING_DATASOURCE_USERNAME:-postgres}"
PGHOST="${BACKUP_PGHOST:-127.0.0.1}"       # dumps run against host PG, not the container
PGPORT="${BACKUP_PGPORT:-5432}"

mkdir -p "$BACKUP_DIR"

for db in "${DBS[@]}"; do
    out="$BACKUP_DIR/${db}-${STAMP}.sql.gz"
    if pg_dump -h "$PGHOST" -p "$PGPORT" -U "$PGUSER" -d "$db" 2>>"$LOG" | gzip > "$out"; then
        size="$(du -h "$out" | cut -f1)"
        echo "$(date '+%F %T') OK   $db -> $out ($size)" >> "$LOG"
        if [[ -n "$BACKUP_REMOTE" ]]; then
            scp -q "$out" "$BACKUP_REMOTE/" 2>>"$LOG" \
                && echo "$(date '+%F %T') OK   $db copied to $BACKUP_REMOTE" >> "$LOG" \
                || echo "$(date '+%F %T') WARN $db remote copy FAILED" >> "$LOG"
        fi
    else
        echo "$(date '+%F %T') FAIL $db dump failed (see above)" >> "$LOG"
        rm -f "$out"
        exit 1
    fi
done

# retention prune
find "$BACKUP_DIR" -name '*.sql.gz' -mtime +"$RETENTION_DAYS" -delete
echo "$(date '+%F %T') DONE retention=${RETENTION_DAYS}d" >> "$LOG"
