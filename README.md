# LynCut

A URL shortener with a dashboard. Paste a long link, get a short one, share it, and see how many people used it.

- **Backend:** Java 21, Spring Boot 3.5, Postgres, Redis (`lyncut-java/`)
- **Frontend:** Next.js 16, React 19, Tailwind CSS 4 (`lyncut-web/`)
- **Deployment:** frontend on Vercel, backend on an AWS EC2 instance (Docker Compose)

> **Status:** the Spring code was written without access to Maven Central, so it has **not been compiled yet**.
> The frontend builds and was checked against a mock API. Run `./scripts/start.sh` first and expect to fix a few
> compile or startup errors. Details and the most likely trouble spots are in
> [`lyncut-java/README.md`](lyncut-java/README.md#verification-status).

## Quick start

You need Docker (running), JDK 21, Maven and Node 22+. On macOS: `brew install openjdk@21 maven node`.

```bash
cp lyncut-java/.env.example lyncut-java/.env    # first time only: set POSTGRES_PASSWORD and JWT_SECRET
./scripts/start.sh                               # starts everything and waits until it is healthy
```

Open **http://localhost:3100**, sign up, and create a link.

```bash
./scripts/status.sh          # what is running, and is it healthy
./scripts/stop.sh            # stop everything, keep your data
./scripts/stop.sh --wipe     # stop everything and delete the local database
```

`make start`, `make stop`, `make status`, `make logs` and `make wipe` do the same thing.

### What `start.sh` does

1. Checks Docker, Java 21+, Maven, Node and your `.env` (and tells you what's missing).
2. Starts Postgres and Redis with `docker compose` and waits for their health checks.
3. Builds the jar (`mvn -DskipTests package`). Use `./scripts/start.sh --no-build` to skip this.
4. Starts the API (`:3000`) and the worker (`:3001`) from the same jar, waiting for `/healthz` on each.
5. Runs `npm install` if needed and starts the frontend (`:3100`).

Logs go to `.run/api.log`, `.run/worker.log` and `.run/web.log`. `stop.sh` shuts the API and worker down
gracefully, so in-flight requests finish and the worker flushes its last visit counts into Postgres.

| Service | URL | Notes |
|---|---|---|
| App (Next.js) | http://localhost:3100 | what you open in the browser |
| API (Spring Boot) | http://localhost:3000 | JSON API and the `/:code` redirects |
| Worker (Spring Boot) | http://localhost:3001 | visit counting, only serves `/healthz` and `/readyz` |
| Postgres | localhost:5432 | database `appdb`, user `app` |
| Redis | localhost:6379 | cache, rate limit data, visit queue |

### Running pieces by hand

Four terminal tabs from the repo root: `make infra`, `make api`, `make worker`, `make install && make web`.

## How it works

```
 Browser ──► Next.js (Vercel)                 dashboard, login, QR codes
    │
    │  JSON over HTTPS (direct from the browser, CORS-allowed)
    ▼
 Spring Boot API ──► Postgres   users and links (schema managed by Flyway)
    │      │
    │      └──────► Redis        link cache, refresh tokens, idempotency keys
    │
    └─ XADD ─► Redis Stream "link:visits"
                     │
               Spring Boot worker (same jar, "worker" profile)
                 consumer: stream ─► counts hash        flusher: counts ─► Postgres (visit_count += n)
```

**Redirect path** (`GET /abc123`): look the code up in Redis (falling back to Postgres and caching it), answer with a
`302`, and push a visit event onto a Redis Stream in the background. Counting never delays the redirect. It's a `302`,
not a `301`, so browsers don't cache it: visits are still counted and a paused link stops working right away.

**Visit counting:** the worker reads events in batches, adds them to a counts hash, and only then acknowledges them.
If it crashes mid-batch the events are delivered again, so you may over-count after a crash but never lose a visit.
`lyncut-java/test-recovery.sh` exercises exactly this.

**Auth:** passwords are hashed with argon2id. Login returns a 15-minute JWT access token and a 7-day opaque refresh
token kept in Redis. Every refresh rotates the token. The frontend refreshes once, even across several tabs.

**Links:** the destination must be `http(s)`. Private and internal addresses (`localhost`, `169.254.169.254`, `10.x`,
and tricks like `::ffff:127.0.0.1`) are refused. Custom codes are 4 to 32 characters from an alphabet without
`0 1 O I l L`. Creating a link accepts an `Idempotency-Key` header so a retry never makes a duplicate.

**Unknown or paused links:** a browser gets a styled "link not found" page with a way to create your own link.
API clients get `{"error":"NOT_FOUND","message":"Link not found."}`.

## API

All errors look like `{"error": "CODE", "message": "..."}`. Request bodies are capped at 16 KB.

| Method | Path | Auth | Purpose |
|---|---|---|---|
| POST | `/api/auth/signup` | no | `{name, email, password}`, returns `{user, accessToken, refreshToken}` |
| POST | `/api/auth/login` | no | `{email, password}`, same response |
| POST | `/api/auth/refresh` | no | `{refreshToken}`, returns new `{accessToken, refreshToken}` |
| POST | `/api/auth/logout` | no | `{refreshToken}`, returns 204 |
| GET | `/api/links?limit=&cursor=` | Bearer | your links, newest first, cursor pagination (`limit` 1 to 100) |
| POST | `/api/links` | Bearer | `{targetUrl, customCode?}`, optional `Idempotency-Key` header |
| PATCH | `/api/links/:code` | Bearer | `{targetUrl}` |
| PATCH | `/api/links/:code/status` | Bearer | `{isActive}` |
| DELETE | `/api/links/:code` | Bearer | returns 204 |
| GET | `/:code` | no | `302` to the destination |
| GET | `/healthz`, `/readyz` | no | liveness, readiness (checks Postgres and Redis) |

Rate limits (per minute, in memory per process): signup and login 5 per IP, refresh 3 per IP, link routes 60 per user.
Over the limit returns `429` with a `Retry-After` header.

## Configuration

Backend, in `lyncut-java/.env` (read automatically; real environment variables win):

| Variable | Default | Meaning |
|---|---|---|
| `POSTGRES_PASSWORD` | (required) | database password |
| `JWT_SECRET` | (required) | 32+ characters, the app refuses to start otherwise |
| `DATABASE_URL` | `jdbc:postgresql://localhost:5432/appdb` | JDBC form, not `postgresql://` |
| `DATABASE_USER` | `app` | |
| `REDIS_URL` | `redis://localhost:6379` | |
| `PORT` | `3000` | API port (the worker uses `WORKER_PORT`, default 3001) |
| `CORS_ORIGINS` | empty (CORS off) | comma-separated browser origins, wildcards allowed |
| `FRONTEND_URL` | empty | used for the buttons on the "link not found" page |
| `BLOCK_PRIVATE_ADDRESSES` | `true` | refuse destinations on private networks |
| `RATE_LIMIT_AUTH_MAX`, `_REFRESH_MAX`, `_API_MAX` | 5, 3, 60 | per-minute limits |
| `WORKER_NAME` | hostname | keep it stable, the worker's pending events are keyed by it |
| `LOG_LEVEL` | `info` | |

Frontend, in `lyncut-web/.env.local`: `NEXT_PUBLIC_API_URL`, the API's public URL (baked in at build time).

## Project layout

```
scripts/              start.sh, stop.sh, status.sh
lyncut-java/          Spring Boot app: API + worker, Flyway migration, Dockerfile, compose files, tests
  src/main/java/com/lyncut/
    auth/ links/ analytics/ web/ config/ shared/
lyncut-web/           Next.js app: landing, auth screens, dashboard, links, settings, command palette (Ctrl/Cmd+K)
```

## Tests

```bash
cd lyncut-java
mvn test       # unit tests, no Docker needed
mvn verify     # adds integration tests (Testcontainers starts real Postgres and Redis)
./test-recovery.sh   # real-process crash test for the visit pipeline (see the script header)
cd ../lyncut-web && npm run typecheck && npm run build
```

## Deployment

Hosts: app on `lyncut.vortexhq.in` (Vercel), API and short links on `lyncut-api.vortexhq.in` (EC2 with an Elastic IP,
HTTPS by Caddy). Short links are built from the API's host, so it is also the domain people see when they share.

- **API on EC2:** follow [`lyncut-java/deploy/README.md`](lyncut-java/deploy/README.md) (instance, Elastic IP, DNS,
  `.env.production`, `./scripts/deploy.sh`).
- **Frontend on Vercel:** Root Directory `lyncut-web`, env var `NEXT_PUBLIC_API_URL=https://lyncut-api.vortexhq.in`.
  See `lyncut-web/README.md`.
- **Sleeping server:** if the instance is stopped when idle, the app shows a "waking the server up" banner and
  retries until the API answers. A short link opened while the box is down won't open.

## Performance

Redirect hot path (`GET /:code` -> 302), measured with k6 (`lyncut-java/load/redirect.js`) on the production
box: one EC2 `t3.small` (2 vCPU, 2 GB), whole stack in Docker, **k6 running on the same host** over localhost
(so Caddy, TLS and network latency are not included, and the load generator competes for the same CPUs).
JVM warmed up first: a cold first run did about 570 req/s, the same test warm does about 1,460.

| Concurrency | req/s | p50 | p95 | p99 | errors |
|---|---|---|---|---|---|
| 5 VUs | 1,020 | 4 ms | 10 ms | 16 ms | 0% |
| 25 VUs | 1,462 | 14 ms | 33 ms | 50 ms | 0% |
| 50 VUs | 1,628 | 26 ms | 60 ms | 89 ms | 0% |
| ramp to 400 VUs | 1,585 (mean) | 89 ms | 287 ms | 441 ms | 0% |

Throughput flattens around 1.6k req/s: the API is CPU-bound on this instance, and past that point extra
concurrency only adds queueing. Memory stayed under the container limits with no restarts or OOM kills
(API about 450 MB of 640 MB, worker about 343 MB of 384 MB at peak).

Click accounting: in the 5, 25 and 50 VU runs the recorded visit counts matched the number of completed
requests exactly (about 250k events). In the 400 VU ramp, where the load generator and the app starve each other
for the two CPUs, 286,127 of 286,187 visits were recorded (60 short, 0.02%). The consumer group showed zero lag,
zero pending and no producer errors, so the missing events never reached it: the stream is capped
(`XADD MAXLEN ~ 100000`) to bound Redis memory, and the unread backlog briefly hit that cap, dropping the oldest
entries. That is the intended trade-off under overload: delivery from the stream to Postgres is at-least-once, but the
producer is fire-and-forget, so analytics can shed events rather than slow redirects or exhaust Redis.

Reproduce: `docker run --rm -i --network host -v $PWD/load:/load grafana/k6 run -e BASE=http://127.0.0.1:3000 -e SEED_LINKS=50 -e STEADY=1 -e VUS=25 /load/redirect.js`
(`SEED_LINKS` stays under the 60 requests/min API rate limit).

## Troubleshooting

| Symptom | Likely cause |
|---|---|
| `start.sh` says port 3000/3001/3100 is in use | another process holds it: `lsof -nP -iTCP:3000 -sTCP:LISTEN` |
| API exits at startup, log mentions `JWT_SECRET` | the secret is empty or under 32 characters |
| Login works in `curl` but the browser shows a CORS error | `CORS_ORIGINS` must exactly match the frontend origin (`http://localhost:3100`); restart the API after changing it |
| Visit counts stay at 0 | the worker isn't running: `./scripts/status.sh`, then `.run/worker.log` |
| Browser console shows a `crxlauncher` hydration warning | a browser extension modifies the page; harmless, try a private window |
| "Waking the server up" banner won't go away | the frontend can't reach `NEXT_PUBLIC_API_URL`; check the API is up and the URL is right |
| Maven build fails | paste the first error, since the Spring code hasn't been compiled before (see Status above) |
