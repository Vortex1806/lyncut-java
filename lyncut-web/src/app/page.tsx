import { Gauge, Power, QrCode, ShieldCheck } from "lucide-react";
import Link from "next/link";
import { Logo } from "@/components/logo";
import { Trace } from "@/components/trace";

const FEATURES = [
  {
    icon: Gauge,
    title: "Redirects served from cache",
    body: "Hot links resolve from Redis before they ever touch the database, so a click doesn't wait on Postgres.",
  },
  {
    icon: Power,
    title: "Switch a link off without deleting it",
    body: "Pause a campaign link, edit its destination later, or bring it back. The short code stays yours.",
  },
  {
    icon: QrCode,
    title: "A QR code for every link",
    body: "Download a crisp PNG for print or slides straight from the link's menu.",
  },
  {
    icon: ShieldCheck,
    title: "Destinations are checked",
    body: "Links to private and internal addresses are refused, and sessions rotate their tokens on every refresh.",
  },
];

export default function Landing() {
  return (
    <div className="relative overflow-hidden">
      <div className="bg-dots pointer-events-none absolute inset-x-0 top-0 h-[720px] [mask-image:linear-gradient(to_bottom,black,transparent)]" />
      <div className="pointer-events-none absolute left-1/2 top-[-260px] size-[640px] -translate-x-1/2 rounded-full bg-signal/20 blur-[140px]" />

      <header className="relative mx-auto flex max-w-6xl items-center justify-between px-6 py-6">
        <Logo />
        <nav className="flex items-center gap-2 text-sm">
          <Link href="/login" className="rounded-lg px-3.5 py-2 text-soft hover:text-text">
            Sign in
          </Link>
          <Link
            href="/signup"
            className="rounded-lg bg-text px-3.5 py-2 font-medium text-ink transition hover:bg-white"
          >
            Get started
          </Link>
        </nav>
      </header>

      <main className="relative">
        <section className="mx-auto grid max-w-6xl items-center gap-14 px-6 pb-24 pt-16 lg:grid-cols-[1.1fr_0.9fr] lg:pt-24">
          <div>
            <h1 className="max-w-[16ch] text-[44px] font-semibold leading-[1.02] tracking-[-0.035em] sm:text-6xl lg:text-[68px]">
              Short links that are quick to make and quicker to open.
            </h1>
            <p className="mt-6 max-w-[46ch] text-lg leading-relaxed text-soft">
              Paste a URL, choose a code if you want one, and share. Track visits, pause links and print QR codes from
              one dashboard.
            </p>
            <div className="mt-9 flex flex-wrap items-center gap-3">
              <Link
                href="/signup"
                className="inline-flex h-12 items-center rounded-lg bg-signal px-6 text-[15px] font-medium text-white shadow-[inset_0_1px_0_rgba(255,255,255,0.25),0_10px_36px_-8px_rgba(124,92,255,0.9)] transition hover:bg-[#8b6dff]"
              >
                Create a free account
              </Link>
              <Link
                href="/login"
                className="inline-flex h-12 items-center rounded-lg border border-line-strong bg-panel px-6 text-[15px] font-medium transition hover:bg-raised"
              >
                Sign in
              </Link>
            </div>
          </div>
          <Trace />
        </section>

        <section className="mx-auto max-w-6xl px-6 pb-28">
          <div className="grid gap-x-16 gap-y-10 border-t border-line pt-14 md:grid-cols-2">
            {FEATURES.map(({ icon: Icon, title, body }) => (
              <div key={title} className="flex gap-4">
                <div className="grid size-10 shrink-0 place-items-center rounded-lg border border-line-strong bg-panel text-signal-soft">
                  <Icon className="size-[18px]" />
                </div>
                <div>
                  <h2 className="font-medium tracking-tight">{title}</h2>
                  <p className="mt-1.5 max-w-[44ch] text-[15px] leading-relaxed text-muted">{body}</p>
                </div>
              </div>
            ))}
          </div>
        </section>
      </main>

      <footer className="relative border-t border-line">
        <div className="mx-auto flex max-w-6xl items-center justify-between px-6 py-8 text-sm text-muted">
          <span>© {new Date().getFullYear()} LynCut</span>
          <Link href="/login" className="hover:text-text">
            Sign in
          </Link>
        </div>
      </footer>
    </div>
  );
}
