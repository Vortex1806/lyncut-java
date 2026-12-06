#!/bin/bash
# Stops the EC2 instance after 30 min without real API traffic.
# Cron: */10 * * * * $HOME/LynCut/lyncut-java/scripts/idle-shutdown.sh
cd "$(dirname "$0")/.." || exit 0

# grace period: never shut down in the first 40 min after boot
[ "$(cut -d. -f1 /proc/uptime)" -lt 2400 ] && exit 0

# Count API request log lines in the last 30 min. RequestLoggingFilter logs one
# "access method=... path=/api/..." line per API call (health probes are excluded here).
N=$(docker compose --env-file .env -f compose.prod.yaml logs --since 30m --no-log-prefix api 2>/dev/null \
    | grep 'access method=' | grep -v -e healthz -e readyz | grep -c .)

if [ "$N" -eq 0 ]; then
  logger "lyncut idle-shutdown: no traffic in 30m, shutting down"
  sudo /sbin/shutdown -h now
fi
