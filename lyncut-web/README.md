# LynCut Web

Dark-mode dashboard and auth screens for LynCut. Next.js 16 (App Router), React 19, Tailwind CSS 4.
Deploys to Vercel on its own; talks to the LynCut Java API running on EC2.

## What's in it

- **Landing, sign in, sign up**: the long-URL-to-short-link animation, inline validation, rate-limit messages.
- **Overview**: all-time visits, active/paused split, most visited links, links created per day, recent links.
- **Links**: search, status filter, sort, pause/resume, edit destination, delete, copy, QR code (PNG download).
- **⌘K / Ctrl+K palette**: jump anywhere, create a link, copy any link's short URL.
- **Settings**: account, API address, live connection check, sign out.
- **Sleeping-server handling**: your EC2 box stops when idle. When the API can't be reached, a banner appears,
  requests keep retrying, and everything resumes once `/healthz` answers.

Charts use only data the API really returns: `visitCount` per link and `createdAt`. There is no per-day click
history in the backend, so the app doesn't draw one.

## Run locally

```bash
cp .env.example .env.local      # point NEXT_PUBLIC_API_URL at your backend
npm install
npm run dev                     # http://localhost:3000 (use another port if the API is on 3000)
```

Typecheck and production build: `npm run typecheck && npm run build`.

## How it talks to the backend

The browser calls the API **directly** (no Next.js proxy). That's deliberate: the backend rate-limits per IP,
and a proxy would make every visitor look like one of Vercel's servers.

- Access token (15 min) and rotating refresh token (7 days) are kept in `localStorage`.
- Refresh is single-flight, and serialised across tabs with the Web Locks API, because the backend rotates the
  refresh token with no grace window.
- Link creation sends an `Idempotency-Key`, so a retry after a dropped connection can't create duplicates.

Because the browser calls the API cross-origin, **the backend must allow your Vercel origin (CORS)**.

## Deploy

### 1. Backend (EC2): allow the frontend origin

CORS is built into the Java API (`CorsConfig`). Set this in `.env` on the server, then redeploy:

```env
CORS_ORIGINS=https://your-app.vercel.app,https://*-your-team.vercel.app
```

Wildcards work, so Vercel preview URLs can be allowed with one pattern. Leave it empty and CORS stays off.

### 2. Frontend (Vercel)

1. Push the repo and **Import Project** in Vercel. Set **Root Directory** to `lyncut-web`.
2. Add one environment variable: `NEXT_PUBLIC_API_URL` = the public HTTPS URL of your API
   (your Cloudflare tunnel / domain, no trailing slash). It must be HTTPS, or the browser will block
   mixed content from your HTTPS Vercel site.
3. Deploy. Then put the resulting URL into `CORS_ORIGINS` on the server.

`NEXT_PUBLIC_*` values are baked in at build time: change the API URL, then redeploy.

### Short links

The backend builds short links from its own `BASE_URL` and serves the `/:code` redirects itself, so shared
links point at your API's domain. The dashboard shows the same address, taken from `NEXT_PUBLIC_API_URL`,
so keep the two in sync (same host as `BASE_URL`).

## Structure

```
src/app/            routes: /, /login, /signup, /dashboard, /dashboard/links, /dashboard/settings
src/components/     shell, command palette, modals, charts, ui primitives
src/lib/api.ts      API client: tokens, refresh, errors, server-asleep detection
src/lib/queries.ts  React Query hooks for links
```
