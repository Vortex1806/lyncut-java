"use client";

import { Command } from "cmdk";
import { Copy, ExternalLink, LayoutDashboard, Link2, LogOut, Plus, QrCode, Settings } from "lucide-react";
import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { toast } from "sonner";
import { shortUrl, type Link } from "@/lib/api";
import { useLinks } from "@/lib/queries";
import { copy, hostOf, stripProtocol } from "@/lib/utils";

export function CommandPalette({
  open,
  onClose,
  onCreate,
  onQr,
  onSignOut,
}: {
  open: boolean;
  onClose: () => void;
  onCreate: () => void;
  onQr: (l: Link) => void;
  onSignOut: () => void;
}) {
  const router = useRouter();
  const { data } = useLinks();

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && onClose();
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [open, onClose]);

  if (!open) return null;

  const run = (fn: () => void) => () => {
    onClose();
    fn();
  };

  const item =
    "flex cursor-pointer items-center gap-3 rounded-lg px-3 py-2.5 text-sm text-soft aria-selected:bg-raised aria-selected:text-text";

  return (
    <div className="fixed inset-0 z-[60] grid place-items-start justify-center p-4 pt-[14vh]">
      <button aria-label="Close" className="absolute inset-0 bg-black/70 backdrop-blur-sm" onClick={onClose} />
      <Command
        label="Command palette"
        className="animate-rise relative w-full max-w-xl overflow-hidden rounded-2xl border border-line-strong bg-panel shadow-2xl"
      >
        <Command.Input
          autoFocus
          placeholder="Search links, or type a command…"
          className="h-14 w-full border-b border-line bg-transparent px-5 text-[15px] outline-none placeholder:text-muted"
        />
        <Command.List className="scroll-thin max-h-[380px] overflow-y-auto p-2">
          <Command.Empty className="px-4 py-10 text-center text-sm text-muted">Nothing matches that.</Command.Empty>

          <Command.Group heading="Actions" className="[&_[cmdk-group-heading]]:px-3 [&_[cmdk-group-heading]]:py-2 [&_[cmdk-group-heading]]:text-xs [&_[cmdk-group-heading]]:text-muted">
            <Command.Item className={item} onSelect={run(onCreate)}>
              <Plus className="size-4 text-signal-soft" /> New link
            </Command.Item>
            <Command.Item className={item} onSelect={run(() => router.push("/dashboard"))}>
              <LayoutDashboard className="size-4" /> Go to overview
            </Command.Item>
            <Command.Item className={item} onSelect={run(() => router.push("/dashboard/links"))}>
              <Link2 className="size-4" /> Go to links
            </Command.Item>
            <Command.Item className={item} onSelect={run(() => router.push("/dashboard/settings"))}>
              <Settings className="size-4" /> Go to settings
            </Command.Item>
            <Command.Item className={item} onSelect={run(onSignOut)}>
              <LogOut className="size-4" /> Sign out
            </Command.Item>
          </Command.Group>

          {data && data.length > 0 && (
            <Command.Group heading="Your links" className="[&_[cmdk-group-heading]]:px-3 [&_[cmdk-group-heading]]:py-2 [&_[cmdk-group-heading]]:text-xs [&_[cmdk-group-heading]]:text-muted">
              {data.slice(0, 100).map((l) => (
                <Command.Item
                  key={l.id}
                  value={`${l.shortCode} ${l.targetUrl}`}
                  className={item}
                  onSelect={run(async () => {
                    if (await copy(shortUrl(l.shortCode))) toast.success(`Copied ${stripProtocol(shortUrl(l.shortCode))}`);
                  })}
                >
                  <Copy className="size-4 shrink-0" />
                  <span className="font-mono text-text">/{l.shortCode}</span>
                  <span className="min-w-0 flex-1 truncate text-muted">{hostOf(l.targetUrl)}</span>
                  <button
                    aria-label={`QR code for ${l.shortCode}`}
                    className="rounded p-1 text-muted hover:text-text"
                    onClick={(e) => {
                      e.stopPropagation();
                      run(() => onQr(l))();
                    }}
                  >
                    <QrCode className="size-4" />
                  </button>
                  <a
                    aria-label={`Open ${l.shortCode}`}
                    href={shortUrl(l.shortCode)}
                    target="_blank"
                    rel="noreferrer"
                    onClick={(e) => e.stopPropagation()}
                    className="rounded p-1 text-muted hover:text-text"
                  >
                    <ExternalLink className="size-4" />
                  </a>
                </Command.Item>
              ))}
            </Command.Group>
          )}
        </Command.List>
      </Command>
    </div>
  );
}
