# services/bbps — future home of the REBUILT BBPS microservice

**Status: placeholder (Phase 0 does NOT put code here).**

## What lives where, right now

| Thing | Location | Rule |
|---|---|---|
| BBPS monolith source (BillAvenue relay) | `..\..\BBPS_UPDATED\BBPS-BACKEND\` | **READ-ONLY** — Phase 0 wraps it in a container via `docker/docker-compose.yml` (build context) |
| BBPS running instance | container `bbps` :8080 (was host jar PID 1880761) | Phase 0 |
| New BBPS microservice backend | **this folder** | starts at Phase 1 refactor |

## Why the monolith keeps running first

Phase 0 proves the container pipeline (build → health gate → nginx path →
rollback) with **zero behavior change**. Only after that is verified does
AEPS follow (Phase 0b), and only after both are stable does real refactoring
start.

## What will eventually be built here (Phase 1+, one change at a time)

- Spring Boot service skeleton (same stack: Java 17 / Boot 3.x, own `Dockerfile`
  that lives IN this folder — no `dockerfile_inline` needed then)
- BillAvenue integration split from the monolith, keeping the v2.8.5 / prepaid
  v2.4.1 contract exactly (envelope, AES-128-CBC, 35-char requestId, ver=2.0
  for complaints)
- The deferred code fixes from the BBPS review, each reported file-by-file:
  Flyway migration (replace `ddl-auto=update`), remove `/api/debug`
  (leak + decryption oracle), secrets out of `application.properties`,
  300 s read timeout, CCF1 wiring, dynamic `agentDeviceInfo`, `txnStatus`-based
  success confirmation
- wallet calls to `payments` service (Phase 2 interlink) instead of local balance logic

## Ground rules (same as everywhere)

- Never modify `BBPS_UPDATED\` — read it, build from it, don't write to it.
- Every existing-code change → report file + line + old code + new code.
- After backend changes → update `..\CONTEXT.md` changelog.
