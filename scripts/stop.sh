#!/usr/bin/env bash
# Stops the frontend, worker and API, then Postgres + Redis.
# Your data is kept. Add --wipe to also delete the local database and Redis data.
# Usage: ./scripts/stop.sh [--wipe]
set -uo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
RUN="$ROOT/.run"
JAVA_DIR="$ROOT/lyncut-java"
WIPE=0
[ "${1:-}" = "--wipe" ] && WIPE=1

ok()   { printf '  \033[32m✓\033[0m %s\n' "$*"; }
warn() { printf '  \033[33m!\033[0m %s\n' "$*"; }

kill_tree() { # pid signal
  local pid=$1 sig=$2 child
  for child in $(pgrep -P "$pid" 2>/dev/null); do kill_tree "$child" "$sig"; done
  kill "-$sig" "$pid" 2>/dev/null || true
}

stop_one() { # name grace_seconds
  local name=$1 grace=$2 pidfile="$RUN/$1.pid" pid i=0
  if [ ! -f "$pidfile" ]; then ok "$name was not started by start.sh"; return; fi
  pid=$(cat "$pidfile")
  if ! kill -0 "$pid" 2>/dev/null; then ok "$name already stopped"; rm -f "$pidfile"; return; fi
  kill_tree "$pid" TERM                       # graceful: API/worker drain and flush counts
  while kill -0 "$pid" 2>/dev/null && [ "$i" -lt "$grace" ]; do sleep 1; i=$((i + 1)); done
  if kill -0 "$pid" 2>/dev/null; then
    warn "$name still running after ${grace}s, forcing it"
    kill_tree "$pid" KILL
  fi
  rm -f "$pidfile"
  ok "$name stopped"
}

echo
echo "Stopping app processes"
stop_one web 10
stop_one worker 30     # does a final flush of counts into Postgres
stop_one api 30        # graceful shutdown drains in-flight requests

echo
echo "Stopping Postgres + Redis"
if command -v docker >/dev/null && docker info >/dev/null 2>&1; then
  if [ "$WIPE" = 1 ]; then
    ( cd "$JAVA_DIR" && docker compose down -v ) && ok "containers and data volumes removed"
  else
    ( cd "$JAVA_DIR" && docker compose stop postgres redis ) >/dev/null 2>&1 && ok "containers stopped (data kept)"
  fi
else
  warn "Docker isn't running, nothing to stop there"
fi

for p in 3000 3001 3100; do
  if lsof -nP -iTCP:"$p" -sTCP:LISTEN >/dev/null 2>&1; then
    warn "port $p is still in use by another process (not started by start.sh):  lsof -nP -iTCP:$p -sTCP:LISTEN"
  fi
done
echo
