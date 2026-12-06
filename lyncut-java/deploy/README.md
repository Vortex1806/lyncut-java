# Deploying the API to EC2

Target: one EC2 instance with an Elastic IP, running Postgres, Redis, the API, the worker and Caddy (HTTPS)
with Docker Compose. Public host: **lyncut-api.vortexhq.in**. The frontend lives on Vercel at `lyncut.vortexhq.in`.

```
Internet ──443──► Caddy ──► API :3000 ──► Postgres, Redis        (only Caddy publishes ports)
                            worker :3001 ◄── Redis stream
```

## 1. Launch the instance (AWS console)

| Setting | Value |
|---|---|
| AMI | Ubuntu Server 24.04 LTS (match the architecture to the instance type) |
| Type | `t4g.medium` (2 vCPU, 4 GB, Graviton) recommended. `t4g.small` (2 GB) can work with the swap the bootstrap adds, but the JVM, worker, Postgres and Redis share it. |
| Storage | 20 GB gp3 (the Docker images and builds need room) |
| Key pair | create or pick one; you'll SSH with it |
| Security group | inbound **22** from *your IP only*, **80** and **443** from anywhere. Nothing else: not 3000, 5432 or 6379. |

## 2. Attach an Elastic IP

EC2 → Elastic IPs → Allocate → Associate with the instance. The address then survives stop/start (a plain public IP
changes every time the instance starts). AWS charges for public IPv4 addresses, roughly $0.005/hour each, whether or
not the instance is running. Check the current price on the AWS pricing page.

## 3. DNS

Add an **A record**: `lyncut-api` → the Elastic IP, at wherever `vortexhq.in` DNS lives.
If that's Cloudflare, set it to **DNS only (grey cloud)**. A proxied record puts Cloudflare in front of Caddy, and the API's
rate limiter then sees a Cloudflare address for every visitor, so everyone shares one rate-limit bucket.

Check from your Mac: `dig +short lyncut-api.vortexhq.in` should print the Elastic IP before you deploy.

## 4. Build the image (GitHub Actions, not the server)

`.github/workflows/build-image.yml` builds `ghcr.io/vortex1806/lyncut-java` (linux/amd64) on every push to `main`
that touches `lyncut-java/`, tagged `latest` and the commit SHA. Push, wait for the green check in the Actions tab.

The server needs to pull it. Pick one:
- make the package public: GitHub -> your profile -> Packages -> lyncut-java -> Package settings -> Change visibility, or
- keep it private and log in once on the server with a classic token that has only `read:packages`:
  `echo <TOKEN> | docker login ghcr.io -u Vortex1806 --password-stdin`

## 5. Prepare the server

The server needs only four files, no source code. From your Mac (repo root `Lyncut Java/`):

```bash
ssh -i ~/Downloads/lyncut-key.pem ubuntu@<ELASTIC_IP> 'mkdir -p ~/lyncut-java/scripts ~/lyncut-java/deploy'
scp -i ~/Downloads/lyncut-key.pem lyncut-java/compose.prod.yaml lyncut-java/Caddyfile lyncut-java/.env.production.example \
  ubuntu@<ELASTIC_IP>:~/lyncut-java/
scp -i ~/Downloads/lyncut-key.pem lyncut-java/scripts/deploy.sh lyncut-java/scripts/idle-shutdown.sh \
  ubuntu@<ELASTIC_IP>:~/lyncut-java/scripts/
scp -i ~/Downloads/lyncut-key.pem lyncut-java/deploy/bootstrap-ec2.sh ubuntu@<ELASTIC_IP>:~/lyncut-java/deploy/
```

Then on the server:

```bash
ssh -i ~/Downloads/lyncut-key.pem ubuntu@<ELASTIC_IP>
sudo bash ~/lyncut-java/deploy/bootstrap-ec2.sh      # add --idle-shutdown to stop the box after 30 idle minutes
exit        # log in again so the docker group takes effect
```

## 6a. Configure and deploy

```bash
cd ~/lyncut-java
cp .env.production.example .env.production
nano .env.production        # POSTGRES_PASSWORD, JWT_SECRET (openssl rand -base64 48), API_DOMAIN, SHORT_DOMAIN, CORS_ORIGINS, FRONTEND_URL
chmod +x scripts/*.sh
./scripts/deploy.sh
```

`deploy.sh` pulls the image, starts everything and waits until it is healthy. It does not build.

## 6b. Connect the frontend

In Vercel: `NEXT_PUBLIC_API_URL=https://lyncut-api.vortexhq.in`, then redeploy (it's baked in at build time).
Open `https://lyncut.vortexhq.in`, sign up, create a link, open the short link in a private window.

## Operating it

```bash
cd ~/lyncut-java
docker compose -f compose.prod.yaml --env-file .env.production ps
docker compose -f compose.prod.yaml --env-file .env.production logs -f api worker caddy
docker stats --no-stream                 # memory check
./scripts/deploy.sh                      # pull latest image and restart
./scripts/deploy.sh <git-sha>            # roll back / pin a specific build
```

Update flow: push to `main`, wait for the Actions run to go green, then run `./scripts/deploy.sh` on the server. Database migrations run when the API starts.

## Things to know

- **Backups are not set up.** Postgres data lives in a Docker volume on one disk. Take EBS snapshots (Data Lifecycle
  Manager) or schedule `pg_dump` to S3 before you put real data in.
- **Idle shutdown:** the instance stops after 30 minutes with no API calls and no link clicks. Something has to start it again
  (the console, or an EventBridge/Lambda you add). While it's stopped the frontend shows "waking the server up",
  and shared short links won't open.
- **Rate limiter** trusts exactly one proxy (Caddy). Don't put another proxy or CDN in front without changing `ClientIp`.
- **Secrets:** `.env.production` stays on the server only (`.gitignore` keeps it out of git).

## Running on a 2 GB instance (t3.small)

`compose.prod.yaml` is sized for 2 GB: Postgres 512 MB, Redis 192 MB (`maxmemory 128mb`), API 640 MB, worker 384 MB, Caddy 64 MB.
That's about 1.8 GB of limits, so the 2 GB swap from the bootstrap script is not optional. Keep it.

- t3 is x86 (not Graviton). Everything here is multi-arch, so nothing changes.
- t3 is burstable. In "unlimited" credit mode (the default) sustained high CPU costs extra; the Maven build in `deploy.sh` is the heaviest thing you'll run.
- Check headroom after deploy: `free -m` and `docker stats --no-stream`. Heavy swap use means it's too small.
