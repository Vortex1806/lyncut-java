#!/usr/bin/env bash
# One-time setup for a fresh Ubuntu 24.04 EC2 instance (works on x86 and Graviton/arm64).
#   sudo bash bootstrap-ec2.sh [--idle-shutdown]
# Installs Docker + Compose, adds 2 GB swap (the JVM, Postgres and Redis are tight on 2 GB RAM),
# and optionally the idle-shutdown cron job.
set -euo pipefail

[ "$(id -u)" = 0 ] || { echo "Run with sudo"; exit 1; }
APP_USER="${SUDO_USER:-ubuntu}"
IDLE=0; [ "${1:-}" = "--idle-shutdown" ] && IDLE=1

echo "==> Packages"
export DEBIAN_FRONTEND=noninteractive
apt-get update -y
apt-get install -y ca-certificates curl gnupg rsync git

echo "==> Docker"
if ! command -v docker >/dev/null; then
  install -m 0755 -d /etc/apt/keyrings
  curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
  chmod a+r /etc/apt/keyrings/docker.asc
  echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo "$VERSION_CODENAME") stable" \
    > /etc/apt/sources.list.d/docker.list
  apt-get update -y
  apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
fi
systemctl enable --now docker
usermod -aG docker "$APP_USER"

echo "==> Swap (2 GB)"
if ! swapon --show | grep -q /swapfile; then
  fallocate -l 2G /swapfile
  chmod 600 /swapfile
  mkswap /swapfile
  swapon /swapfile
  grep -q '^/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi
sysctl -w vm.swappiness=10 >/dev/null
echo 'vm.swappiness=10' > /etc/sysctl.d/99-swappiness.conf

if [ "$IDLE" = 1 ]; then
  echo "==> Idle shutdown cron (every 10 min)"
  HOME_DIR=$(getent passwd "$APP_USER" | cut -d: -f6)
  echo "*/10 * * * * $APP_USER $HOME_DIR/lyncut-java/scripts/idle-shutdown.sh" > /etc/cron.d/lyncut-idle-shutdown
  echo "$APP_USER ALL=(root) NOPASSWD: /sbin/shutdown" > /etc/sudoers.d/lyncut-shutdown
  chmod 440 /etc/sudoers.d/lyncut-shutdown
fi

echo
echo "Done. Log out and back in once (so the docker group applies), then deploy the app."
