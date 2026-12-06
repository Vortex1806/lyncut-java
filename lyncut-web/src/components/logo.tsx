import Link from "next/link";

/** A diagonal cut through a link: two chain halves split by a bright slash. */
export function LogoMark({ size = 28 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 32 32" fill="none" aria-hidden>
      <defs>
        <linearGradient id="lg" x1="4" y1="28" x2="28" y2="4" gradientUnits="userSpaceOnUse">
          <stop stopColor="#7c5cff" />
          <stop offset="1" stopColor="#35e0d0" />
        </linearGradient>
      </defs>
      <rect x="1" y="1" width="30" height="30" rx="9" fill="#0d0d14" stroke="#2b2b3d" />
      <path d="M9 19.5l-1.2 1.2a3.6 3.6 0 005.1 5.1l2.4-2.4" stroke="#a592ff" strokeWidth="2.2" strokeLinecap="round" />
      <path d="M23 12.5l1.2-1.2a3.6 3.6 0 00-5.1-5.1l-2.4 2.4" stroke="#35e0d0" strokeWidth="2.2" strokeLinecap="round" />
      <path d="M8 24L24 8" stroke="url(#lg)" strokeWidth="2.4" strokeLinecap="round" />
    </svg>
  );
}

export function Logo({ href = "/" }: { href?: string }) {
  return (
    <Link href={href} className="inline-flex items-center gap-2.5 font-semibold tracking-tight">
      <LogoMark />
      <span className="text-[17px]">LynCut</span>
    </Link>
  );
}
