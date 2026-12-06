"use client";

import { Copy, ExternalLink, Pencil, Plus, QrCode, Search, Trash2 } from "lucide-react";
import { useMemo, useState } from "react";
import { toast } from "sonner";
import { useShell } from "@/components/shell";
import { Button, Field, Modal, Switch } from "@/components/ui";
import { shortUrl, type Link } from "@/lib/api";
import { useDeleteLink, useLinks, useToggleLink, useUpdateLink } from "@/lib/queries";
import { cn, compact, copy, normalizeUrl, stripProtocol, timeAgo } from "@/lib/utils";

type Filter = "all" | "active" | "paused";
type Sort = "newest" | "visits";

export default function LinksPage() {
  const { openCreate, openQr } = useShell();
  const { data, isLoading, isError } = useLinks();
  const toggle = useToggleLink();
  const del = useDeleteLink();
  const update = useUpdateLink();

  const [q, setQ] = useState("");
  const [filter, setFilter] = useState<Filter>("all");
  const [sort, setSort] = useState<Sort>("newest");
  const [editing, setEditing] = useState<Link | null>(null);
  const [editUrl, setEditUrl] = useState("");
  const [editErr, setEditErr] = useState<string>();
  const [deleting, setDeleting] = useState<Link | null>(null);

  const rows = useMemo(() => {
    const term = q.trim().toLowerCase();
    return (data ?? [])
      .filter((l) => (filter === "all" ? true : filter === "active" ? l.isActive : !l.isActive))
      .filter((l) => !term || l.shortCode.toLowerCase().includes(term) || l.targetUrl.toLowerCase().includes(term))
      .sort((a, b) =>
        sort === "visits" ? b.visitCount - a.visitCount : +new Date(b.createdAt) - +new Date(a.createdAt),
      );
  }, [data, q, filter, sort]);

  function startEdit(l: Link) {
    setEditing(l);
    setEditUrl(l.targetUrl);
    setEditErr(undefined);
  }

  async function saveEdit(e: React.FormEvent) {
    e.preventDefault();
    if (!editing) return;
    const target = normalizeUrl(editUrl);
    try {
      const u = new URL(target);
      if (u.protocol !== "http:" && u.protocol !== "https:") throw new Error();
    } catch {
      setEditErr("Enter a valid http or https URL.");
      return;
    }
    try {
      await update.mutateAsync({ shortCode: editing.shortCode, targetUrl: target });
      setEditing(null);
    } catch {
      /* toast shown by the mutation */
    }
  }

  const seg = (value: string, current: string, set: (v: never) => void, label: string) => (
    <button
      key={value}
      aria-pressed={current === value}
      onClick={() => set(value as never)}
      className={cn(
        "rounded-md px-3 py-1.5 text-[13px] capitalize transition",
        current === value ? "bg-raised text-text" : "text-muted hover:text-text",
      )}
    >
      {label}
    </button>
  );

  return (
    <div className="space-y-5">
      <div className="flex items-center justify-between gap-4">
        <h1 className="text-2xl font-semibold tracking-tight">Links</h1>
        <Button onClick={openCreate}>
          <Plus className="size-4" />
          New link
        </Button>
      </div>

      <div className="flex flex-wrap items-center gap-3">
        <div className="flex h-10 min-w-[220px] flex-1 items-center gap-2 rounded-lg border border-line-strong bg-panel px-3 focus-within:border-signal focus-within:ring-4 focus-within:ring-signal/15">
          <Search className="size-4 text-muted" />
          <input
            value={q}
            onChange={(e) => setQ(e.target.value)}
            placeholder="Search code or destination"
            aria-label="Search links"
            className="h-full flex-1 bg-transparent text-sm outline-none placeholder:text-muted"
          />
        </div>
        <div role="group" aria-label="Status filter" className="flex rounded-lg border border-line-strong p-0.5">
          {(["all", "active", "paused"] as const).map((f) => seg(f, filter, setFilter as (v: never) => void, f))}
        </div>
        <div role="group" aria-label="Sort" className="flex rounded-lg border border-line-strong p-0.5">
          {seg("newest", sort, setSort as (v: never) => void, "Newest")}
          {seg("visits", sort, setSort as (v: never) => void, "Most visited")}
        </div>
      </div>

      {isError ? (
        <div className="rounded-2xl border border-danger/30 bg-danger/10 p-6 text-sm text-danger">
          Couldn&apos;t load your links. Check your connection and refresh.
        </div>
      ) : (
        <div className="overflow-hidden rounded-2xl border border-line bg-panel">
          <div className="hidden grid-cols-[minmax(0,1.1fr)_minmax(0,1.5fr)_80px_80px_150px] gap-4 border-b border-line px-5 py-3 text-xs text-muted md:grid">
            <span>Short link</span>
            <span>Destination</span>
            <span className="text-right">Visits</span>
            <span>Active</span>
            <span className="text-right">Actions</span>
          </div>

          {isLoading ? (
            Array.from({ length: 5 }, (_, i) => (
              <div key={i} className="border-b border-line px-5 py-4 last:border-0">
                <div className="skeleton h-9 rounded-lg" />
              </div>
            ))
          ) : rows.length === 0 ? (
            <div className="px-6 py-16 text-center">
              <p className="font-medium">{data?.length ? "No links match" : "No links yet"}</p>
              <p className="mt-1 text-sm text-muted">
                {data?.length ? "Try a different search or filter." : "Create your first short link to see it here."}
              </p>
            </div>
          ) : (
            <ul>
              {rows.map((l) => (
                <li
                  key={l.id}
                  className="grid grid-cols-[1fr_auto] items-center gap-x-4 gap-y-2 border-b border-line px-5 py-4 last:border-0 md:grid-cols-[minmax(0,1.1fr)_minmax(0,1.5fr)_80px_80px_150px]"
                >
                  <div className="min-w-0">
                    <p className={cn("truncate font-mono text-[14px]", !l.isActive && "text-muted line-through decoration-muted/50")}>
                      {stripProtocol(shortUrl(l.shortCode))}
                    </p>
                    <p className="text-xs text-muted">{timeAgo(l.createdAt)}</p>
                  </div>
                  <p className="order-last col-span-2 min-w-0 truncate text-[13px] text-soft md:order-none md:col-span-1" title={l.targetUrl}>
                    {l.targetUrl}
                  </p>
                  <span className="hidden text-right text-sm tabular-nums md:block">{compact(l.visitCount)}</span>
                  <div className="hidden md:block">
                    <Switch
                      checked={l.isActive}
                      label={`${l.isActive ? "Pause" : "Activate"} ${l.shortCode}`}
                      onChange={(v) => toggle.mutate({ shortCode: l.shortCode, isActive: v })}
                    />
                  </div>
                  <div className="flex items-center justify-end gap-0.5">
                    <div className="mr-2 md:hidden">
                      <Switch
                        checked={l.isActive}
                        label={`${l.isActive ? "Pause" : "Activate"} ${l.shortCode}`}
                        onChange={(v) => toggle.mutate({ shortCode: l.shortCode, isActive: v })}
                      />
                    </div>
                    <IconBtn
                      label="Copy link"
                      onClick={async () => (await copy(shortUrl(l.shortCode))) && toast.success("Copied")}
                    >
                      <Copy className="size-4" />
                    </IconBtn>
                    <IconBtn label="QR code" onClick={() => openQr(l)}>
                      <QrCode className="size-4" />
                    </IconBtn>
                    <a
                      href={shortUrl(l.shortCode)}
                      target="_blank"
                      rel="noreferrer"
                      aria-label="Open link"
                      className="rounded-md p-2 text-muted hover:bg-raised hover:text-text"
                    >
                      <ExternalLink className="size-4" />
                    </a>
                    <IconBtn label="Edit destination" onClick={() => startEdit(l)}>
                      <Pencil className="size-4" />
                    </IconBtn>
                    <IconBtn label="Delete link" danger onClick={() => setDeleting(l)}>
                      <Trash2 className="size-4" />
                    </IconBtn>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}

      <Modal open={!!editing} onClose={() => setEditing(null)} title="Edit destination">
        <form onSubmit={saveEdit} noValidate className="space-y-4">
          <p className="font-mono text-sm text-muted">{editing && stripProtocol(shortUrl(editing.shortCode))}</p>
          <Field
            label="Destination URL"
            value={editUrl}
            onChange={(e) => setEditUrl(e.target.value)}
            error={editErr}
            spellCheck={false}
            autoCapitalize="off"
          />
          <Button type="submit" size="lg" loading={update.isPending} className="w-full">
            Save changes
          </Button>
        </form>
      </Modal>

      <Modal open={!!deleting} onClose={() => setDeleting(null)} title="Delete this link?">
        <p className="text-sm leading-relaxed text-soft">
          <span className="font-mono text-text">{deleting && stripProtocol(shortUrl(deleting.shortCode))}</span> will stop
          working for everyone who has it. This can&apos;t be undone.
        </p>
        <div className="mt-6 flex gap-2">
          <Button variant="outline" className="flex-1" onClick={() => setDeleting(null)}>
            Keep link
          </Button>
          <Button
            variant="danger"
            className="flex-1"
            loading={del.isPending}
            onClick={async () => {
              if (!deleting) return;
              try {
                await del.mutateAsync(deleting.shortCode);
                setDeleting(null);
              } catch {
                /* toast shown by the mutation */
              }
            }}
          >
            Delete link
          </Button>
        </div>
      </Modal>
    </div>
  );
}

function IconBtn({
  label,
  onClick,
  danger,
  children,
}: {
  label: string;
  onClick: () => void;
  danger?: boolean;
  children: React.ReactNode;
}) {
  return (
    <button
      aria-label={label}
      title={label}
      onClick={onClick}
      className={cn(
        "rounded-md p-2 text-muted transition hover:bg-raised",
        danger ? "hover:text-danger" : "hover:text-text",
      )}
    >
      {children}
    </button>
  );
}
