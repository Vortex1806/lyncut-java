"use client";

import { LogOut } from "lucide-react";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { Button } from "@/components/ui";
import { API_URL, logout, ping } from "@/lib/api";
import { useServerState, useSession } from "@/lib/hooks";

function Row({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="flex flex-col gap-1 border-t border-line py-4 first:border-0 sm:flex-row sm:items-center sm:justify-between">
      <dt className="text-sm text-muted">{label}</dt>
      <dd className="min-w-0 break-all text-sm">{children}</dd>
    </div>
  );
}

export default function SettingsPage() {
  const router = useRouter();
  const session = useSession();
  const server = useServerState();
  const [latency, setLatency] = useState<number | null | "checking">("checking");

  useEffect(() => {
    let live = true;
    const t0 = performance.now();
    ping().then((ok) => live && setLatency(ok ? Math.round(performance.now() - t0) : null));
    return () => {
      live = false;
    };
  }, []);

  return (
    <div className="max-w-2xl space-y-6">
      <h1 className="text-2xl font-semibold tracking-tight">Settings</h1>

      <section className="rounded-2xl border border-line bg-panel px-5">
        <h2 className="pb-1 pt-5 text-[15px] font-medium">Account</h2>
        <dl>
          <Row label="Name">{session?.user.name}</Row>
          <Row label="Email">{session?.user.email}</Row>
        </dl>
      </section>

      <section className="rounded-2xl border border-line bg-panel px-5">
        <h2 className="pb-1 pt-5 text-[15px] font-medium">Connection</h2>
        <dl>
          <Row label="API">
            <span className="font-mono">{API_URL}</span>
          </Row>
          <Row label="Status">
            <span className="inline-flex items-center gap-2">
              <span
                className={`size-2 rounded-full ${
                  latency === "checking" ? "bg-muted" : latency === null || server === "asleep" ? "bg-warn" : "bg-ok"
                }`}
              />
              {latency === "checking"
                ? "Checking…"
                : latency === null || server === "asleep"
                  ? "Asleep or unreachable"
                  : `Online · ${latency} ms round trip`}
            </span>
          </Row>
        </dl>
      </section>

      <section className="rounded-2xl border border-line bg-panel p-5">
        <h2 className="text-[15px] font-medium">Session</h2>
        <p className="mt-1 text-sm text-muted">
          Signing out ends this session on this device. Your links stay exactly as they are.
        </p>
        <Button
          variant="danger"
          className="mt-4"
          onClick={async () => {
            await logout();
            router.replace("/login");
          }}
        >
          <LogOut className="size-4" />
          Sign out
        </Button>
      </section>
    </div>
  );
}
