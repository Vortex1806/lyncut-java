"use client";

import { Command, LayoutDashboard, Link2, LogOut, Plus, Search, Settings } from "lucide-react";
import NextLink from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";
import { logout, type Link } from "@/lib/api";
import { useHydrated, useSession } from "@/lib/hooks";
import { cn } from "@/lib/utils";
import { CommandPalette } from "./command-palette";
import { CreateLinkModal } from "./create-link-modal";
import { Logo } from "./logo";
import { QrModal } from "./qr-modal";
import { Button, Kbd } from "./ui";

type Ctx = { openCreate: () => void; openQr: (l: Link) => void; openPalette: () => void };
const ShellCtx = createContext<Ctx | null>(null);
export const useShell = () => {
  const c = useContext(ShellCtx);
  if (!c) throw new Error("useShell outside DashboardShell");
  return c;
};

const NAV = [
  { href: "/dashboard", label: "Overview", icon: LayoutDashboard },
  { href: "/dashboard/links", label: "Links", icon: Link2 },
  { href: "/dashboard/settings", label: "Settings", icon: Settings },
] as const;

export function DashboardShell({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();
  const hydrated = useHydrated();
  const session = useSession();
  const [createOpen, setCreateOpen] = useState(false);
  const [paletteOpen, setPaletteOpen] = useState(false);
  const [qr, setQr] = useState<Link | null>(null);

  useEffect(() => {
    if (hydrated && !session) router.replace("/login");
  }, [hydrated, session, router]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === "k") {
        e.preventDefault();
        setPaletteOpen((o) => !o);
      }
    };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, []);

  const openCreate = useCallback(() => setCreateOpen(true), []);
  const openPalette = useCallback(() => setPaletteOpen(true), []);
  const openQr = useCallback((l: Link) => setQr(l), []);
  const ctx = useMemo(() => ({ openCreate, openQr, openPalette }), [openCreate, openQr, openPalette]);

  if (!hydrated || !session) {
    return (
      <div className="grid min-h-dvh place-items-center">
        <div className="size-8 animate-spin rounded-full border-2 border-line-strong border-t-signal" />
      </div>
    );
  }

  const initials = session.user.name
    .split(/\s+/)
    .map((p) => p[0])
    .slice(0, 2)
    .join("")
    .toUpperCase();

  const signOut = async () => {
    await logout();
    router.replace("/login");
  };

  return (
    <ShellCtx.Provider value={ctx}>
      <div className="min-h-dvh lg:grid lg:grid-cols-[248px_minmax(0,1fr)]">
        <aside className="sticky top-0 hidden h-dvh flex-col border-r border-line bg-panel/60 px-4 py-5 lg:flex">
          <div className="px-2">
            <Logo href="/dashboard" />
          </div>
          <Button className="mt-6 w-full" onClick={openCreate}>
            <Plus className="size-4" />
            New link
          </Button>
          <nav className="mt-6 space-y-1" aria-label="Main">
            {NAV.map(({ href, label, icon: Icon }) => {
              const active = href === "/dashboard" ? pathname === href : pathname.startsWith(href);
              return (
                <NextLink
                  key={href}
                  href={href}
                  aria-current={active ? "page" : undefined}
                  className={cn(
                    "flex items-center gap-3 rounded-lg px-3 py-2 text-[14px] transition",
                    active ? "bg-raised text-text" : "text-muted hover:bg-raised/60 hover:text-text",
                  )}
                >
                  <Icon className={cn("size-4", active && "text-signal-soft")} />
                  {label}
                </NextLink>
              );
            })}
          </nav>
          <div className="mt-auto flex items-center gap-3 rounded-xl border border-line bg-panel p-3">
            <div className="grid size-9 shrink-0 place-items-center rounded-full bg-gradient-to-br from-signal to-trace text-[13px] font-semibold text-ink">
              {initials}
            </div>
            <div className="min-w-0 flex-1">
              <p className="truncate text-[13px] font-medium">{session.user.name}</p>
              <p className="truncate text-xs text-muted">{session.user.email}</p>
            </div>
            <button onClick={signOut} aria-label="Sign out" className="rounded-md p-1.5 text-muted hover:bg-raised hover:text-text">
              <LogOut className="size-4" />
            </button>
          </div>
        </aside>

        <div className="min-w-0">
          <header className="sticky top-0 z-30 flex h-14 items-center gap-3 border-b border-line bg-ink/80 px-4 backdrop-blur sm:px-8">
            <div className="lg:hidden">
              <Logo href="/dashboard" />
            </div>
            <button
              onClick={openPalette}
              className="ml-auto hidden h-9 w-72 items-center gap-2 rounded-lg border border-line-strong bg-panel px-3 text-sm text-muted transition hover:border-muted/50 sm:flex"
            >
              <Search className="size-4" />
              <span>Search or jump to…</span>
              <span className="ml-auto flex gap-1">
                <Kbd>
                  <Command className="inline size-3" />
                </Kbd>
                <Kbd>K</Kbd>
              </span>
            </button>
            <Button size="sm" className="ml-auto sm:ml-0 lg:hidden" onClick={openCreate}>
              <Plus className="size-4" />
              New
            </Button>
          </header>

          <main className="mx-auto max-w-[1100px] px-4 pb-28 pt-8 sm:px-8 lg:pb-12">{children}</main>

          <nav
            aria-label="Main"
            className="fixed inset-x-0 bottom-0 z-30 grid grid-cols-3 border-t border-line bg-panel/95 backdrop-blur lg:hidden"
          >
            {NAV.map(({ href, label, icon: Icon }) => {
              const active = href === "/dashboard" ? pathname === href : pathname.startsWith(href);
              return (
                <NextLink
                  key={href}
                  href={href}
                  aria-current={active ? "page" : undefined}
                  className={cn("flex flex-col items-center gap-1 py-2.5 text-xs", active ? "text-text" : "text-muted")}
                >
                  <Icon className={cn("size-5", active && "text-signal-soft")} />
                  {label}
                </NextLink>
              );
            })}
          </nav>
        </div>
      </div>

      <CreateLinkModal
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        onQr={(l) => {
          setCreateOpen(false);
          setQr(l);
        }}
      />
      <QrModal link={qr} onClose={() => setQr(null)} />
      <CommandPalette
        open={paletteOpen}
        onClose={() => setPaletteOpen(false)}
        onCreate={openCreate}
        onQr={openQr}
        onSignOut={signOut}
      />
    </ShellCtx.Provider>
  );
}
