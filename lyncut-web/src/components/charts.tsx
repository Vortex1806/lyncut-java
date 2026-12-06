"use client";

import { useState } from "react";
import { cn } from "@/lib/utils";

/** Card with a Chart / Table switch. Every value is reachable without hovering. */
export function ChartCard({
  title,
  subtitle,
  table,
  children,
  className,
}: {
  title: string;
  subtitle: string;
  table: { head: [string, string]; rows: Array<[string, number]> };
  children: React.ReactNode;
  className?: string;
}) {
  const [view, setView] = useState<"chart" | "table">("chart");
  return (
    <section className={cn("rounded-2xl border border-line bg-panel p-5", className)}>
      <div className="flex items-start justify-between gap-4">
        <div>
          <h2 className="text-[15px] font-medium tracking-tight">{title}</h2>
          <p className="mt-0.5 text-[13px] text-muted">{subtitle}</p>
        </div>
        <div role="group" aria-label="View" className="flex rounded-lg border border-line-strong p-0.5 text-xs">
          {(["chart", "table"] as const).map((v) => (
            <button
              key={v}
              aria-pressed={view === v}
              onClick={() => setView(v)}
              className={cn(
                "rounded-md px-2.5 py-1 capitalize transition",
                view === v ? "bg-raised text-text" : "text-muted hover:text-text",
              )}
            >
              {v}
            </button>
          ))}
        </div>
      </div>
      <div className="mt-5">
        {view === "chart" ? (
          children
        ) : (
          <div className="scroll-thin max-h-72 overflow-auto">
            <table className="w-full text-sm">
              <thead>
                <tr className="text-left text-xs text-muted">
                  <th className="pb-2 font-normal">{table.head[0]}</th>
                  <th className="pb-2 text-right font-normal">{table.head[1]}</th>
                </tr>
              </thead>
              <tbody>
                {table.rows.map(([k, v]) => (
                  <tr key={k} className="border-t border-line">
                    <td className="py-2 font-mono text-soft">{k}</td>
                    <td className="py-2 text-right tabular-nums">{v.toLocaleString("en")}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </section>
  );
}

type Row = { label: string; value: number; detail?: string };

/** Horizontal bars: 20px thick, 4px rounded data end, value at the tip. */
export function BarList({ rows, unit }: { rows: Row[]; unit: string }) {
  const max = Math.max(1, ...rows.map((r) => r.value));
  const [hover, setHover] = useState<number | null>(null);
  return (
    <ul className="space-y-2.5">
      {rows.map((r, i) => (
        <li
          key={r.label}
          tabIndex={0}
          onPointerEnter={() => setHover(i)}
          onPointerLeave={() => setHover(null)}
          onFocus={() => setHover(i)}
          onBlur={() => setHover(null)}
          className="group relative grid grid-cols-[minmax(0,7.5rem)_1fr] items-center gap-3 rounded-md"
        >
          <span className="truncate font-mono text-[13px] text-soft">/{r.label}</span>
          <div className="flex items-center gap-2.5">
            <div
              className={cn("h-5 rounded-r-[4px] bg-signal transition-[filter,width]", hover === i && "brightness-125")}
              style={{ width: `max(3px, ${(r.value / max) * 100}% - 3rem)` }}
            />
            <span className="text-[13px] tabular-nums text-text">{r.value.toLocaleString("en")}</span>
          </div>
          {hover === i && r.detail && (
            <div
              role="tooltip"
              className="pointer-events-none absolute -top-9 left-24 z-10 max-w-[80%] truncate rounded-lg border border-line-strong bg-raised px-2.5 py-1.5 text-xs shadow-xl"
            >
              <span className="font-semibold text-text">{r.value.toLocaleString("en")}</span>
              <span className="ml-1.5 text-muted">
                {unit} · {r.detail}
              </span>
            </div>
          )}
        </li>
      ))}
    </ul>
  );
}

type Col = { label: string; value: number };

/** Columns: capped at 24px, 4px rounded tops, square at the baseline. */
export function Columns({ data, unit }: { data: Col[]; unit: string }) {
  const max = Math.max(1, ...data.map((d) => d.value));
  const [hover, setHover] = useState<number | null>(null);
  const ticks = [max, Math.round(max / 2), 0].filter((v, i, a) => a.indexOf(v) === i);
  return (
    <div className="flex gap-3">
      <div className="flex h-40 flex-col justify-between pb-0 text-right text-[11px] tabular-nums text-muted" aria-hidden>
        {ticks.map((t) => (
          <span key={t}>{t}</span>
        ))}
      </div>
      <div className="relative flex-1">
        <div className="pointer-events-none absolute inset-x-0 top-0 h-40" aria-hidden>
          <div className="absolute inset-x-0 top-0 border-t border-line" />
          <div className="absolute inset-x-0 top-1/2 border-t border-line" />
        </div>
        <div className="relative flex h-40 items-end border-b border-line-strong">
          {data.map((d, i) => (
            <div
              key={d.label}
              tabIndex={0}
              onPointerEnter={() => setHover(i)}
              onPointerLeave={() => setHover(null)}
              onFocus={() => setHover(i)}
              onBlur={() => setHover(null)}
              aria-label={`${d.label}: ${d.value} ${unit}`}
              className="relative flex h-full flex-1 items-end justify-center"
            >
              <div
                className={cn(
                  "w-full max-w-6 rounded-t-[4px] bg-trace transition-[filter]",
                  hover === i && "brightness-125",
                )}
                style={{ height: d.value === 0 ? 2 : `${(d.value / max) * 100}%`, opacity: d.value === 0 ? 0.25 : 1 }}
              />
              {hover === i && (
                <div
                  role="tooltip"
                  className="pointer-events-none absolute -top-8 left-1/2 z-10 -translate-x-1/2 whitespace-nowrap rounded-lg border border-line-strong bg-raised px-2.5 py-1.5 text-xs shadow-xl"
                >
                  <span className="font-semibold">{d.value}</span>
                  <span className="ml-1.5 text-muted">
                    {unit} · {d.label}
                  </span>
                </div>
              )}
            </div>
          ))}
        </div>
        <div className="mt-2 flex text-[11px] text-muted">
          {data.map((d, i) => (
            <span key={d.label} className="flex-1 text-center">
              {i === 0 || i === data.length - 1 || i === Math.floor(data.length / 2) ? d.label : ""}
            </span>
          ))}
        </div>
      </div>
    </div>
  );
}

/** Thin segmented bar: one whole split into two parts. No text inside. */
export function SplitBar({ a, b, aLabel, bLabel }: { a: number; b: number; aLabel: string; bLabel: string }) {
  const total = a + b;
  const pa = total ? (a / total) * 100 : 0;
  return (
    <div>
      <div
        role="img"
        aria-label={`${a} ${aLabel}, ${b} ${bLabel}`}
        className="flex h-2 gap-0.5 overflow-hidden rounded-full"
      >
        <div className="rounded-full bg-signal" style={{ width: `${pa}%` }} />
        <div className="flex-1 rounded-full bg-line-strong" style={{ display: total && b === 0 ? "none" : undefined }} />
      </div>
      <div className="mt-3 flex gap-5 text-[13px] text-muted">
        <span className="flex items-center gap-2">
          <span className="size-2 rounded-full bg-signal" />
          {aLabel} <b className="font-medium text-text">{a}</b>
        </span>
        <span className="flex items-center gap-2">
          <span className="size-2 rounded-full bg-line-strong" />
          {bLabel} <b className="font-medium text-text">{b}</b>
        </span>
      </div>
    </div>
  );
}
