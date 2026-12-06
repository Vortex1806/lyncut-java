"use client";

import { useEffect, useState } from "react";

const EXAMPLES = [
  {
    long: "https://www.example-store.com/collections/summer-2026/products/linen-overshirt?utm_source=newsletter&utm_medium=email&utm_campaign=july-drop&variant=4417720",
    short: "lyn.cut/linen",
  },
  {
    long: "https://docs.google.com/document/d/1x9Qw7hT2vB0kLmN3pRsUyZaE5cGfJd8HiOqWtXeYb4A/edit?usp=sharing&tab=t.0",
    short: "lyn.cut/q3-plan",
  },
  {
    long: "https://github.com/acme-platform/infra-monorepo/pull/2481/files#diff-9f2c1b7a4e6d",
    short: "lyn.cut/pr2481",
  },
];

const STRANDS = [48, 112, 176, 240, 304, 368];

/**
 * LynCut's signature moment: a long URL breaks into strands that converge on one
 * short link. It cycles through real-looking examples and respects reduced motion.
 */
export function Trace({ className = "" }: { className?: string }) {
  const [i, setI] = useState(0);

  useEffect(() => {
    const t = setInterval(() => setI((v) => (v + 1) % EXAMPLES.length), 4200);
    return () => clearInterval(t);
  }, []);

  const ex = EXAMPLES[i]!;

  return (
    <div className={`mx-auto w-full max-w-[420px] select-none ${className}`} aria-hidden>
      <div className="rounded-xl border border-line bg-panel/80 p-4 shadow-[0_0_0_1px_rgba(255,255,255,0.02)]">
        <p className="break-all font-mono text-[11.5px] leading-[1.65] text-muted">{ex.long}</p>
      </div>

      <svg viewBox="0 0 416 132" className="-my-px block h-[132px] w-full" fill="none">
        <defs>
          <linearGradient id="strand" x1="0" y1="0" x2="0" y2="132" gradientUnits="userSpaceOnUse">
            <stop stopColor="#3a3a52" />
            <stop offset="0.45" stopColor="#7c5cff" />
            <stop offset="1" stopColor="#35e0d0" />
          </linearGradient>
        </defs>
        {STRANDS.map((x, n) => (
          <path
            key={`${i}-${x}`}
            d={`M${x} 0 C${x} 62, 208 58, 208 132`}
            stroke="url(#strand)"
            strokeWidth="1.6"
            strokeLinecap="round"
            pathLength={1}
            strokeDasharray={1}
            className="animate-trace"
            style={{ animationDelay: `${n * 90}ms` }}
          />
        ))}
      </svg>

      <div className="flex justify-center">
        <div
          key={i}
          className="animate-rise rounded-full border border-signal/50 bg-signal/10 px-5 py-2 font-mono text-[15px] text-text shadow-[0_0_32px_-4px_rgba(124,92,255,0.6)]"
          style={{ animationDelay: "700ms" }}
        >
          {ex.short}
        </div>
      </div>
    </div>
  );
}
