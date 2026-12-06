/**
 * LynCut API client.
 *
 * - Talks to the backend directly from the browser (no Next.js proxy) so the
 *   backend's per-IP rate limiter sees the visitor's real address.
 * - Access token (15 min JWT) + rotating refresh token (7 d) live in localStorage
 *   so every tab shares one session.
 * - Refresh is single-flight in this tab AND serialised across tabs with the
 *   Web Locks API, because the backend rotates the refresh token with no grace
 *   window: two tabs refreshing at once would invalidate each other.
 * - Gateway errors / network failures become SERVER_ASLEEP: the EC2 box is
 *   stopped when idle and takes about a minute to wake up.
 */

export const API_URL = (process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:3000").replace(/\/+$/, "");

export type User = { id: string; name: string; email: string };

export type Link = {
  id: string;
  shortCode: string;
  targetUrl: string;
  isActive: boolean;
  visitCount: number;
  createdAt: string;
  updatedAt: string;
};

export type LinkPage = { items: Link[]; nextCursor: string | null };

type Session = {
  user: User;
  accessToken: string;
  refreshToken: string;
};

export class ApiError extends Error {
  constructor(
    public status: number,
    public code: string,
    message: string,
    public retryAfter?: number,
  ) {
    super(message);
    this.name = "ApiError";
  }
}

/* ---------------------------------------------------------------- session */

const KEY = "lyncut.session";
let cache: Session | null | undefined;
const listeners = new Set<() => void>();

function read(): Session | null {
  if (typeof window === "undefined") return null;
  if (cache !== undefined) return cache;
  try {
    const raw = window.localStorage.getItem(KEY);
    cache = raw ? (JSON.parse(raw) as Session) : null;
  } catch {
    cache = null;
  }
  return cache;
}

function write(next: Session | null) {
  cache = next;
  try {
    if (next) window.localStorage.setItem(KEY, JSON.stringify(next));
    else window.localStorage.removeItem(KEY);
  } catch {
    /* storage blocked: session lives in memory only */
  }
  listeners.forEach((l) => l());
}

if (typeof window !== "undefined") {
  window.addEventListener("storage", (e) => {
    if (e.key === KEY) {
      cache = undefined;
      listeners.forEach((l) => l());
    }
  });
}

export const sessionStore = {
  get: read,
  subscribe(l: () => void) {
    listeners.add(l);
    return () => listeners.delete(l);
  },
  set: write,
};

function jwtExp(token: string): number {
  try {
    const part = token.split(".")[1] ?? "";
    const json = JSON.parse(atob(part.replace(/-/g, "+").replace(/_/g, "/")));
    return typeof json.exp === "number" ? json.exp * 1000 : 0;
  } catch {
    return 0;
  }
}

/* ------------------------------------------------------- server asleep bus */

type AwakeState = "unknown" | "up" | "asleep";
let awake: AwakeState = "unknown";
const awakeListeners = new Set<() => void>();

export const serverState = {
  get: () => awake,
  subscribe(l: () => void) {
    awakeListeners.add(l);
    return () => awakeListeners.delete(l);
  },
  set(next: AwakeState) {
    if (awake === next) return;
    awake = next;
    awakeListeners.forEach((l) => l());
  },
};

const GATEWAY = new Set([502, 503, 504, 521, 522, 523, 524, 530]);

/* ---------------------------------------------------------------- request */

type Opts = {
  method?: string;
  body?: unknown;
  auth?: boolean;
  headers?: Record<string, string>;
  signal?: AbortSignal;
};

async function raw(path: string, opts: Opts, token?: string): Promise<Response> {
  const headers: Record<string, string> = { Accept: "application/json", ...opts.headers };
  if (opts.body !== undefined) headers["Content-Type"] = "application/json";
  if (token) headers.Authorization = `Bearer ${token}`;

  let res: Response;
  try {
    res = await fetch(`${API_URL}${path}`, {
      method: opts.method ?? "GET",
      headers,
      body: opts.body !== undefined ? JSON.stringify(opts.body) : undefined,
      signal: opts.signal,
    });
  } catch (err) {
    if ((err as Error).name === "AbortError") throw err;
    serverState.set("asleep");
    throw new ApiError(0, "SERVER_ASLEEP", "The server is waking up. This can take about a minute.");
  }

  if (GATEWAY.has(res.status)) {
    serverState.set("asleep");
    throw new ApiError(res.status, "SERVER_ASLEEP", "The server is waking up. This can take about a minute.");
  }
  serverState.set("up");
  return res;
}

async function toError(res: Response): Promise<ApiError> {
  let code = "ERROR";
  let message = `Request failed (${res.status})`;
  try {
    const j = (await res.json()) as { error?: string; message?: string };
    if (j.error) code = j.error;
    if (j.message) message = j.message;
  } catch {
    /* non-JSON body */
  }
  const ra = Number(res.headers.get("Retry-After"));
  return new ApiError(res.status, code, message, Number.isFinite(ra) && ra > 0 ? ra : undefined);
}

let refreshing: Promise<string> | null = null;

/** Returns a fresh access token, refreshing at most once across tabs. */
async function refreshAccessToken(staleToken: string | undefined): Promise<string> {
  if (refreshing) return refreshing;

  const run = async (): Promise<string> => {
    const current = read();
    if (!current) throw new ApiError(401, "UNAUTHORIZED", "Please sign in again.");

    // Another tab already rotated the tokens while we waited for the lock.
    if (staleToken && current.accessToken !== staleToken && jwtExp(current.accessToken) - Date.now() > 5_000) {
      return current.accessToken;
    }

    const res = await raw("/api/auth/refresh", {
      method: "POST",
      body: { refreshToken: current.refreshToken },
    });
    if (!res.ok) {
      if (res.status === 401 || res.status === 400) write(null);
      throw await toError(res);
    }
    const data = (await res.json()) as { accessToken: string; refreshToken: string };
    write({ ...current, accessToken: data.accessToken, refreshToken: data.refreshToken });
    return data.accessToken;
  };

  const locked = () =>
    typeof navigator !== "undefined" && "locks" in navigator
      ? navigator.locks.request("lyncut-refresh", run)
      : run();

  refreshing = locked().finally(() => {
    refreshing = null;
  });
  return refreshing;
}

async function validToken(): Promise<string | undefined> {
  const s = read();
  if (!s) return undefined;
  // Refresh proactively in the last 30 s so a request never races expiry.
  if (jwtExp(s.accessToken) - Date.now() < 30_000) return refreshAccessToken(s.accessToken);
  return s.accessToken;
}

export async function request<T>(path: string, opts: Opts = {}): Promise<T> {
  const needsAuth = opts.auth !== false;
  let token = needsAuth ? await validToken() : undefined;
  if (needsAuth && !token) throw new ApiError(401, "UNAUTHORIZED", "Please sign in.");

  let res = await raw(path, opts, token);
  if (res.status === 401 && needsAuth) {
    token = await refreshAccessToken(token);
    res = await raw(path, opts, token);
  }
  if (!res.ok) throw await toError(res);
  if (res.status === 204) return undefined as T;
  return (await res.json()) as T;
}

/* ------------------------------------------------------------------- auth */

export async function login(email: string, password: string): Promise<User> {
  const data = await request<Session>("/api/auth/login", { method: "POST", body: { email, password }, auth: false });
  write(data);
  return data.user;
}

export async function signup(name: string, email: string, password: string): Promise<User> {
  const data = await request<Session>("/api/auth/signup", {
    method: "POST",
    body: { name, email, password },
    auth: false,
  });
  write(data);
  return data.user;
}

export async function logout(): Promise<void> {
  const s = read();
  write(null);
  if (!s) return;
  try {
    await request("/api/auth/logout", { method: "POST", body: { refreshToken: s.refreshToken }, auth: false });
  } catch {
    /* already signed out locally; the refresh token expires on its own */
  }
}

/* ------------------------------------------------------------------ links */

export const links = {
  list(cursor?: string, limit = 50) {
    const q = new URLSearchParams({ limit: String(limit) });
    if (cursor) q.set("cursor", cursor);
    return request<LinkPage>(`/api/links?${q}`);
  },
  create(targetUrl: string, customCode?: string, idempotencyKey: string = crypto.randomUUID()) {
    return request<Link>("/api/links", {
      method: "POST",
      body: { targetUrl, ...(customCode ? { customCode } : {}) },
      headers: { "Idempotency-Key": idempotencyKey },
    });
  },
  update(shortCode: string, targetUrl: string) {
    return request<Link>(`/api/links/${encodeURIComponent(shortCode)}`, { method: "PATCH", body: { targetUrl } });
  },
  setActive(shortCode: string, isActive: boolean) {
    return request<Link>(`/api/links/${encodeURIComponent(shortCode)}/status`, {
      method: "PATCH",
      body: { isActive },
    });
  },
  remove(shortCode: string) {
    return request<void>(`/api/links/${encodeURIComponent(shortCode)}`, { method: "DELETE" });
  },
};

/** Polls /healthz until the backend answers (used by the "waking up" banner). */
export async function ping(signal?: AbortSignal): Promise<boolean> {
  try {
    const res = await raw("/healthz", { signal });
    return res.ok;
  } catch {
    return false;
  }
}

// Host shown in short links. Falls back to the API host; set NEXT_PUBLIC_SHORT_URL for a nicer one.
const SHORT_URL = (process.env.NEXT_PUBLIC_SHORT_URL || API_URL).replace(/\/+$/, "");

export function shortUrl(code: string): string {
  return `${SHORT_URL}/${code}`;
}
