"use client";

import { useEffect, useState } from "react";
import { useWakePolling } from "@/lib/hooks";

/** Shown while the (on-demand) backend is unreachable; hides itself when it answers. */
export function WakeBanner() {
  const state = useWakePolling();
  const [secs, setSecs] = useState(0);

  useEffect(() => {
    if (state !== "asleep") {
      setSecs(0);
      return;
    }
    const t = setInterval(() => setSecs((s) => s + 1), 1000);
    return () => clearInterval(t);
  }, [state]);

  if (state !== "asleep") return null;

  return (
    <div
      role="status"
      aria-live="polite"
      className="fixed inset-x-0 top-0 z-[100] flex items-center justify-center gap-3 border-b border-warn/30 bg-[#1a1409]/95 px-4 py-2 text-sm text-warn backdrop-blur"
    >
      <span className="size-2 animate-pulse-dot rounded-full bg-warn" />
      <span>
        Waking the server up. It sleeps when idle and takes about a minute to start.
        <span className="ml-2 font-mono text-warn/70">{secs}s</span>
      </span>
    </div>
  );
}
