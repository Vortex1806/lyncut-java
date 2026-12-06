#!/usr/bin/env bash
# Starts the whole local stack: Postgres + Redis (Docker), Java API, Java worker, Next.js frontend.
# Usage: ./scripts/start.sh [--no-build]
# Logs and PID files live in .run/ . Stop everything with ./scripts/stop.sh
set -uo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
RUN="$ROOT/.run"
JAVA_DIR="$ROOT/lyncut-java"
WEB_DIR="$ROOT/lyncut-web"
JAR="$JAVA_DIR/target/lyncut-1.0.0.jar"
API_PORT=3000
WORKER_PORT=3001
WEB_PORT=3100
BUILD=1
[ "${1:-}" = "--no-build" ] && BUILD=0

mkdir -p "$RUN"

say()  { printf '\n\033[1m%s\033[0m\n' "$*"; }
ok()   { printf '  \033[32m✓\033[0m %s\n' "$*"; }
warn() { printf '  \033[33m!\033[0m %s\n' "$*"; }
die()  { printf '  \033[31m✗ %s\033[0m\n' "$*" >&2; exit 1; }

alive()    { [ -f "$RUN/$1.pid" ] && kill -0 "$(cat "$RUN/$1.pid")" 2>/dev/null; }
port_busy() { lsof -nP -iTCP:"$1" -sTCP:LISTEN >/dev/null 2>&1; }

wait_for() { # name url timeout_seconds
  local name=$1 url=$2 timeout=$3 i=0
  while [ "$i" -lt "$timeout" ]; do
    if curl -fs -o /dev/null "$url" 2>/dev/null; then ok "$name is up  ($url)"; return 0; fi
    if ! alive "$name"; then
      echo "---- last lines of $RUN/$name.log ----"; tail -n 25 "$RUN/$name.log"
      die "$name exited during startup"
    fi
    sleep 1; i=$((i + 1))
  done
  tail -n 25 "$RUN/$name.log"
  die "$name did not answer on $url within ${timeout}s (log: .run/$name.log)"
}

start_bg() { # name dir command...
  local name=$1 dir=$2; shift 2
  if alive "$name"; then ok "$name already running (pid $(cat "$RUN/$name.pid"))"; return 1; fi
  ( cd "$dir" && nohup "$@" >"$RUN/$name.log" 2>&1 & echo $! >"$RUN/$name.pid" )
  return 0
}

say "Checking prerequisites"
command -v docker >/dev/null || die "docker not found. Install Docker Desktop and start it."
docker info >/dev/null 2>&1   || die "Docker is installed but not running. Start Docker Desktop."
command -v java >/dev/null   || die "java not found. Install JDK 21:  brew install openjdk@21"
JV=$(java -version 2>&1 | head -1 | sed -E 's/.*"([0-9]+).*/\1/')
[ "${JV:-0}" -ge 21 ] 2>/dev/null || die "JDK 21+ required (found ${JV:-unknown})"
command -v mvn >/dev/null    || die "mvn not found:  brew install maven"
command -v node >/dev/null   || die "node not found. Install Node 22+."
command -v npm >/dev/null    || die "npm not found."
command -v curl >/dev/null   || die "curl not found."
command -v lsof >/dev/null   || die "lsof not found."
ok "docker, java $JV, mvn, node $(node -v)"

[ -f "$JAVA_DIR/.env" ] || die "lyncut-java/.env missing. cp lyncut-java/.env.example lyncut-java/.env and fill in POSTGRES_PASSWORD and JWT_SECRET."
grep -q '^POSTGRES_PASSWORD=.\+' "$JAVA_DIR/.env" || die "POSTGRES_PASSWORD is empty in lyncut-java/.env"
grep -q '^JWT_SECRET=.\{32,\}'   "$JAVA_DIR/.env" || die "JWT_SECRET in lyncut-java/.env must be 32+ characters (openssl rand -base64 48)"
if [ ! -f "$WEB_DIR/.env.local" ]; then
  cp "$WEB_DIR/.env.example" "$WEB_DIR/.env.local"
  sed -i.bak "s#^NEXT_PUBLIC_API_URL=.*#NEXT_PUBLIC_API_URL=http://localhost:$API_PORT#" "$WEB_DIR/.env.local" && rm -f "$WEB_DIR/.env.local.bak"
  warn "created lyncut-web/.env.local"
fi

for spec in "api:$API_PORT" "worker:$WORKER_PORT" "web:$WEB_PORT"; do
  n=${spec%%:*}; p=${spec##*:}
  if port_busy "$p" && ! alive "$n"; then
    die "port $p is already in use by something else (needed for $n). Free it:  lsof -nP -iTCP:$p -sTCP:LISTEN"
  fi
done

say "Postgres + Redis"
( cd "$JAVA_DIR" && docker compose up -d --wait postgres redis ) || die "docker compose failed"
ok "postgres :5432, redis :6379 healthy"

say "Building the Java app"
if [ "$BUILD" = 1 ] || [ ! -f "$JAR" ]; then
  ( cd "$JAVA_DIR" && mvn -q -DskipTests package ) || die "Maven build failed (re-run without -q:  cd lyncut-java && mvn -DskipTests package)"
  ok "built target/lyncut-1.0.0.jar"
else
  ok "skipped (--no-build)"
fi

say "API (:$API_PORT)"
start_bg api "$JAVA_DIR" java -jar "$JAR" && wait_for api "http://localhost:$API_PORT/healthz" 120

say "Worker (:$WORKER_PORT)"
start_bg worker "$JAVA_DIR" java -jar "$JAR" --spring.profiles.active=worker && wait_for worker "http://localhost:$WORKER_PORT/healthz" 120

say "Frontend (:$WEB_PORT)"
if [ ! -d "$WEB_DIR/node_modules" ]; then ( cd "$WEB_DIR" && npm install ) || die "npm install failed"; fi
start_bg web "$WEB_DIR" npm run dev -- -p "$WEB_PORT" && wait_for web "http://localhost:$WEB_PORT" 90

cat <<EOF

  \033[1mLynCut is running\033[0m
    App          http://localhost:$WEB_PORT
    API          http://localhost:$API_PORT      (health: /healthz)
    Worker       http://localhost:$WORKER_PORT      (health: /healthz)
    Logs         .run/api.log  .run/worker.log  .run/web.log
    Stop         ./scripts/stop.sh
EOF
