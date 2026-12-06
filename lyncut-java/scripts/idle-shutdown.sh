#!/bin/bash
# Stops the EC2 instance after 30 min without real traffic (dashboard/API calls OR link clicks).
# Optional: install with  sudo bash deploy/bootstrap-ec2.sh --idle-shutdown
# Cron: */10 * * * * $HOME/lyncut-java/scripts/idle-shutdown.sh
cd "$(dirname "$0")/.." || exit 0
COMPOSE="docker compose --env-file .env.production -f compose.prod.yaml"

# grace period: never shut down in the first 40 min after boot
[ "$(cut -d. -f1 /proc/uptime)" -lt 2400 ] && exit 0

# Fail safe: if we cannot read the logs or Redis, do NOT shut down.
LOGS=$($COMPOSE logs --since 30m --no-log-prefix api 2>/dev/null) || exit 0

# 1) API/dashboard traffic: RequestLoggingFilter writes one "access method=" line per API call.
N=$(printf '%s\n' "$LOGS" | grep 'access method=' | grep -v -e healthz -e readyz | grep -c .)
[ "$N" -gt 0 ] && exit 0

# 2) Link clicks are not logged (hot path), but every one adds an entry to the visit stream.
#    last-generated-id is "<unix ms>-<seq>".
LAST_MS=$($COMPOSE exec -T redis redis-cli XINFO STREAM link:visits 2>/dev/null \
          | tr -d '\r' | awk '/^last-generated-id$/ {getline; split($0, a, "-"); print a[1]}')
if [ -n "$LAST_MS" ]; then
  AGE_S=$(( $(date +%s) - LAST_MS / 1000 ))
  [ "$AGE_S" -lt 1800 ] && exit 0
fi

logger "lyncut idle-shutdown: no traffic in 30m, shutting down"
sudo /sbin/shutdown -h now
