#!/usr/bin/env bash
# Pull the prebuilt image from GHCR and (re)start the production stack. Nothing is built on the server.
# Usage on the EC2 box:   ./scripts/deploy.sh [image-tag]     (default: latest; a git SHA works for rollbacks)
set -euo pipefail
cd "$(dirname "$0")/.."

[ -f .env.production ] || { echo "Missing .env.production  (cp .env.production.example .env.production, then fill it in)"; exit 1; }
set -a; . ./.env.production; set +a
export IMAGE_TAG="${1:-${IMAGE_TAG:-latest}}"

COMPOSE="docker compose -f compose.prod.yaml --env-file .env.production"

echo "Pulling image tag: ${IMAGE_TAG}"
$COMPOSE pull api
echo "Starting..."
$COMPOSE up -d --remove-orphans --wait --wait-timeout 300

echo
$COMPOSE ps
echo
echo "Public health (needs DNS + certificate, may take a minute on the first deploy):"
curl -fsS "https://${API_DOMAIN}/healthz" && echo || echo "not reachable yet: check DNS for ${API_DOMAIN} and '$COMPOSE logs caddy'"

docker image prune -f >/dev/null
