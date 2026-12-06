"use client";

import { useEffect, useSyncExternalStore } from "react";
import { ping, serverState, sessionStore } from "./api";

const noSession = () => null;
const unknown = () => "unknown" as const;

export function useSession() {
  const s = useSyncExternalStore(sessionStore.subscribe, sessionStore.get, noSession);
  return s;
}

export function useHydrated() {
  return useSyncExternalStore(
    () => () => {},
    () => true,
    () => false,
  );
}

export function useServerState() {
  return useSyncExternalStore(serverState.subscribe, serverState.get, unknown);
}

/** While the server is marked asleep, poll /healthz every 4 s until it answers. */
export function useWakePolling() {
  const state = useServerState();
  useEffect(() => {
    if (state !== "asleep") return;
    const ctl = new AbortController();
    let stop = false;
    (async () => {
      while (!stop) {
        if (await ping(ctl.signal)) return;
        await new Promise((r) => setTimeout(r, 4000));
      }
    })();
    return () => {
      stop = true;
      ctl.abort();
    };
  }, [state]);
  return state;
}
