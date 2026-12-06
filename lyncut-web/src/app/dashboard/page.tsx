"use client";

import { Copy, Plus } from "lucide-react";
import NextLink from "next/link";
import { useMemo } from "react";
import { toast } from "sonner";
import { BarList, ChartCard, Columns, SplitBar } from "@/components/charts";
import { useShell } from "@/components/shell";
import { Button } from "@/components/ui";
import { shortUrl } from "@/lib/api";
import { useSession } from "@/lib/hooks";
import { useLinks } from "@/lib/queries";
import { compact, copy, hostOf, stripProtocol, timeAgo } from "@/lib/utils";

function greeting() {
  const h = new Date().getHours();
  return h < 5 ? "Working late" : h < 12 ? "Good morning" : h < 18 ? "Good afternoon" : "Good evening";
}

export default function Overview() {
  const session = useSession();
  const { openCreate } = useShell();
  const { data, isLoading, isError, isFetching } = useLinks();

  const stats = useMemo(() => {
    const all = data ?? [];
    const visits = all.reduce((n, l) => n + l.visitCount, 0);
    const active = all.filter((l) => l.isActive).length;
    const top = [...all].sort((a, b) => b.visitCount - a.visitCount).filter((l) => l.visitCount > 0).slice(0, 7);

    // Links created per day over the last 14 days (local time).
    const days: { label: string; value: number }[] = [];
    const today = new Date();
    today.setHours(0, 0, 0, 0);
    for (let i = 13; i >= 0; i--) {
      const d = new Date(today);
      d.setDate(d.getDate() - i);
      days.push({ label: d.toLocaleDateString("en", { month: "short", day: "numeric" }), value: 0 });
    }
    for (const l of all) {
      const c = new Date(l.createdAt);
      c.setHours(0, 0, 0, 0);
      const idx = 13 - Math.round((today.getTime() - c.getTime()) / 86_400_000);
      if (idx >= 0 && idx < 14) days[idx]!.value++;
    }
    return { all, visits, active, paused: all.length - active, top, days };
  }, [data]);

  if (isError) {
    return (
      <div className="rounded-2xl border border-danger/30 bg-danger/10 p-6 text-sm text-danger">
        Couldn&apos;t load your links. Check your connection and refresh.
      </div>
    );
  }

  const empty = !isLoading && stats.all.length === 0;

  return (
    <div className="space-y-6">
      <div className="flex items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">
            {greeting()}, {session?.user.name.split(" ")[0]}
          </h1>
          <p className="mt-1 text-sm text-muted">Here&apos;s how your links are doing.</p>
        </div>
        <div className="hidden sm:block">
          <Button onClick={openCreate}>
            <Plus className="size-4" />
            New link
          </Button>
        </div>
      </div>

      {empty ? (
        <div className="bg-dots grid place-items-center rounded-2xl border border-dashed border-line-strong px-6 py-20 text-center">
          <h2 className="text-lg font-medium">No links yet</h2>
          <p className="mt-1.5 max-w-sm text-sm text-muted">Paste a long URL and get a short one you can share right away.</p>
          <Button className="mt-6" onClick={openCreate}>
            <Plus className="size-4" />
            Create your first link
          </Button>
        </div>
      ) : (
        <>
          <div className={`grid gap-4 lg:grid-cols-[1.4fr_1fr] ${isFetching && !isLoading ? "opacity-80" : ""}`}>
            <section className="relative overflow-hidden rounded-2xl border border-line bg-panel p-6">
              <div className="pointer-events-none absolute -right-20 -top-24 size-64 rounded-full bg-signal/15 blur-[80px]" />
              <p className="text-sm text-muted">All-time visits</p>
              {isLoading ? (
                <div className="skeleton mt-3 h-14 w-48 rounded-lg" />
              ) : (
                <p className="mt-2 text-[56px] font-semibold leading-none tracking-[-0.04em]">
                  {compact(stats.visits)}
                </p>
              )}
              <p className="mt-3 text-sm text-muted">
                across {stats.all.length.toLocaleString("en")} {stats.all.length === 1 ? "link" : "links"}
                {stats.all.length > 0 && stats.visits > 0 && (
                  <> · about {Math.round(stats.visits / stats.all.length).toLocaleString("en")} per link</>
                )}
              </p>
            </section>

            <section className="rounded-2xl border border-line bg-panel p-6">
              <p className="text-sm text-muted">Link status</p>
              <p className="mb-5 mt-2 text-3xl font-semibold tracking-tight">
                {isLoading ? <span className="skeleton inline-block h-8 w-16 rounded" /> : stats.all.length}
                <span className="ml-2 text-base font-normal text-muted">total</span>
              </p>
              <SplitBar a={stats.active} b={stats.paused} aLabel="Active" bLabel="Paused" />
            </section>
          </div>

          <div className="grid gap-4 lg:grid-cols-2">
            <ChartCard
              title="Most visited links"
              subtitle="All-time visits per link"
              table={{ head: ["Link", "Visits"], rows: stats.top.map((l) => [`/${l.shortCode}`, l.visitCount]) }}
            >
              {stats.top.length ? (
                <BarList
                  unit="visits"
                  rows={stats.top.map((l) => ({ label: l.shortCode, value: l.visitCount, detail: hostOf(l.targetUrl) }))}
                />
              ) : (
                <p className="py-10 text-center text-sm text-muted">
                  {isLoading ? "Loading…" : "No visits yet. Share a link and they'll show up here."}
                </p>
              )}
            </ChartCard>

            <ChartCard
              title="Links created"
              subtitle="Per day, last 14 days"
              table={{ head: ["Day", "Created"], rows: stats.days.map((d) => [d.label, d.value]) }}
            >
              <Columns data={stats.days} unit="created" />
            </ChartCard>
          </div>

          <section className="rounded-2xl border border-line bg-panel">
            <div className="flex items-center justify-between px-5 py-4">
              <h2 className="text-[15px] font-medium tracking-tight">Recent links</h2>
              <NextLink href="/dashboard/links" className="text-sm text-signal-soft hover:underline">
                View all
              </NextLink>
            </div>
            <ul>
              {isLoading
                ? Array.from({ length: 4 }, (_, i) => (
                    <li key={i} className="border-t border-line px-5 py-4">
                      <div className="skeleton h-9 rounded-lg" />
                    </li>
                  ))
                : stats.all.slice(0, 5).map((l) => (
                    <li key={l.id} className="flex items-center gap-4 border-t border-line px-5 py-3.5">
                      <div className="min-w-0 flex-1">
                        <p className="truncate font-mono text-[14px]">{stripProtocol(shortUrl(l.shortCode))}</p>
                        <p className="truncate text-[13px] text-muted">{l.targetUrl}</p>
                      </div>
                      <span className="hidden text-[13px] text-muted sm:block">{timeAgo(l.createdAt)}</span>
                      <span className="w-14 text-right text-sm tabular-nums">{compact(l.visitCount)}</span>
                      <button
                        aria-label={`Copy ${l.shortCode}`}
                        onClick={async () => (await copy(shortUrl(l.shortCode))) && toast.success("Copied")}
                        className="rounded-md p-2 text-muted hover:bg-raised hover:text-text"
                      >
                        <Copy className="size-4" />
                      </button>
                    </li>
                  ))}
            </ul>
          </section>
        </>
      )}
    </div>
  );
}
