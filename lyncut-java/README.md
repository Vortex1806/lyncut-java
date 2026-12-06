# LynCut (Java / Spring Boot)

LynCut backend: Redis-cached redirects, asynchronous visit analytics via Redis Streams, Postgres as the
source of truth (schema managed by Flyway). Serves the JSON API for the Next.js frontend in `../lyncut-web`.

> **Status: written but not yet compiled.** It was produced in a sandbox that could not reach Maven
> Central. See [Verification status](#verification-status) before trusting it.

## Stack

Java 21, Spring Boot 3.5 (Web, Validation, Data JPA, Data Redis/Lettuce), Flyway, PostgreSQL, Redis,
argon2id (Spring Security Crypto + Bouncy Castle), JJWT, JUnit 5 + Testcontainers, Docker Compose.

## Layout

| Concern | Where |
|---|---|
| API and worker | one app: default profile = API, `worker` profile = analytics worker |
| Routes + validation | `@RestController` + Bean Validation on request records (`*Dtos.java`) |
| Auth | `AuthInterceptor` (JWT) registered in `WebConfig`; refresh tokens rotate in Redis via Lua |
| Rate limiting | `FixedWindowRateLimiter` + `RateLimitInterceptor` (in-memory, per process) |
| Idempotent link creation | `IdempotencyService`, used by `LinkController.create` |
| Errors | `GlobalExceptionHandler`, `{error, message}` JSON |
| Headers, CORS, logging | `SecurityHeadersFilter`, `CorsConfig`, `RequestLoggingFilter` (+ JSON logs in `prod`) |
| Database | JPA entities + Flyway `V1__init.sql` |
| Visit analytics | `VisitConsumer`, `VisitFlusher`, started by `WorkerRuntime` |
| Shutdown | `ShutdownState` (readiness flips first) + Spring graceful shutdown |
| Config | `LyncutProperties` (`@Validated`: a short `JWT_SECRET` stops startup) |
| Tests | JUnit 5 + MockMvc (`*Test` unit, `*IT` integration via Testcontainers) |

## Run locally

```bash
cd lyncut-java
cp .env.example .env              # set POSTGRES_PASSWORD and JWT_SECRET (32+ chars)
docker compose up -d              # Postgres + Redis
mvn spring-boot:run               # API on :3000 (Flyway migrates on startup)
mvn spring-boot:run -Dspring-boot.run.profiles=worker   # worker on :3001 (second terminal)
```

`DATABASE_URL` is the **JDBC** form here (`jdbc:postgresql://host:5432/appdb`) with `DATABASE_USER`
and `POSTGRES_PASSWORD` separate, not the `postgresql://user:pass@host/db` form.

## Tests

```bash
mvn test        # unit tests only, no Docker needed
mvn verify      # + integration tests (Testcontainers starts real Postgres 17 and Redis 8; needs Docker)
```

`test-recovery.sh` is the same manual crash-recovery check as before; it needs a built jar
(`mvn -DskipTests package`).

## Deploy

Full EC2 guide (instance, Elastic IP, DNS, HTTPS, first deploy, operating it): [`deploy/README.md`](deploy/README.md).
In short: `compose.prod.yaml` runs Postgres, Redis, the API, the worker and Caddy (automatic HTTPS), and
`./scripts/deploy.sh` pulls the prebuilt image (built by GitHub Actions) and starts it on the server.

Notes:

- **No `migrate` container.** The API runs Flyway on startup; the worker has Flyway disabled and waits for the API to be healthy.
- **Memory.** The container limits add up to about 2.9 GB (API 768 MB, worker 512 MB, Postgres 1 GB, Redis 512 MB, Caddy 128 MB); real use is lower. Use a 4 GB instance (`t4g.medium`), or a 2 GB one with the swap the bootstrap script adds.
- **Slow start-up.** Health-check start periods are 60 s.
- `scripts/idle-shutdown.sh` counts the `access method=` log lines from `RequestLoggingFilter` and also checks the age of the newest visit event, so link clicks count as activity.

## Behaviour notes

- **URL parsing** uses `java.net.URI`: a URL containing a raw space (`https://a.com/x y`) is rejected as invalid. A bare origin still gets the trailing `/`.
- **Rate limiting** is in memory per process. IPv6 clients are bucketed by /56.
- **Request body cap** (16 KB) checks `Content-Length` only.
- **Ids** for new rows are UUIDs (`TEXT` column).
- A pagination cursor that is unknown or belongs to another user returns 400.
- Two simultaneous signups with one email: one gets 409 (the unique index decides).

## Verification status

What was actually run (JDK 21, no Spring on the classpath): the pure-Java logic (`ShortCodes`, `UrlSafety`
including the SSRF cases such as `169.254.169.254`, `::ffff:127.0.0.1`, decimal `2130706433`, `FixedWindowRateLimiter`,
IPv6 /56 keying) passed a harness that mirrors the unit tests, and every Java file parses cleanly.

What has **not** been compiled or run: everything that touches Spring, JPA, Redis, JJWT or Testcontainers.
Run `mvn verify` first and expect to fix a few things. The most likely spots:

1. `VisitConsumer.claimOrphanedMessages()` uses `StreamOperations.pending(...)` and `claim(... XClaimOptions ...)`;
   the Spring Data Redis stream API has shifted between versions.
2. `LyncutProperties` (record + nested `@DefaultValue` record binding).
3. JPA mappings against the Flyway schema (`BaseEntity`, `Instant` <-> `timestamptz`).
4. JJWT 0.12 builder/parser calls in `JwtService`.

## Version note

Spring Boot 3.5 reached open-source end of life on 30 June 2026; the current line is 4.1. This port targets
3.5 because it is the version the APIs above were written against. Moving to 4.x is a separate step (Jackson 3,
modularised starters, moved test annotations).
