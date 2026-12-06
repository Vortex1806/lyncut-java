#!/usr/bin/env bash
# Shows what is running. Usage: ./scripts/status.sh
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
RUN="$ROOT/.run"

row() { # name port url
  local name=$1 port=$2 url=$3 pid="-" state="stopped" health="-"
  if [ -f "$RUN/$name.pid" ] && kill -0 "$(cat "$RUN/$name.pid")" 2>/dev/null; then
    pid=$(cat "$RUN/$name.pid"); state="running"
    if curl -fs -o /dev/null "$url" 2>/dev/null; then health="healthy"; else health="not answering"; fi
  fi
  printf '  %-8s %-9s pid %-7s :%-5s %s\n' "$name" "$state" "$pid" "$port" "$health"
}

echo
row api 3000 http://localhost:3000/healthz
row worker 3001 http://localhost:3001/healthz
row web 3100 http://localhost:3100
if command -v docker >/dev/null && docker info >/dev/null 2>&1; then
  echo
  ( cd "$ROOT/lyncut-java" && docker compose ps --format 'table {{.Service}}\t{{.State}}\t{{.Health}}' postgres redis ) 2>/dev/null | sed 's/^/  /'
fi
echo
