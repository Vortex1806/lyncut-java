"use client";

import { Check, Copy, QrCode } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import { shortUrl, type Link } from "@/lib/api";
import { errMessage, useCreateLink } from "@/lib/queries";
import { copy, normalizeUrl, stripProtocol } from "@/lib/utils";
import { Button, Field, Modal } from "./ui";

// Mirrors the backend alphabet: no 0, 1, I, L, O or lowercase l.
const CODE_RE = /^[2-9a-hj-km-zA-HJ-KM-NP-Z]{4,32}$/;

export function CreateLinkModal({
  open,
  onClose,
  onQr,
}: {
  open: boolean;
  onClose: () => void;
  onQr: (link: Link) => void;
}) {
  const [url, setUrl] = useState("");
  const [code, setCode] = useState("");
  const [errors, setErrors] = useState<{ url?: string; code?: string }>({});
  const [created, setCreated] = useState<Link | null>(null);
  const [copied, setCopied] = useState(false);
  const create = useCreateLink();
  // One key per attempt: a retry after a dropped connection can't create a duplicate.
  const key = useRef(crypto.randomUUID());

  useEffect(() => {
    if (open) {
      setUrl("");
      setCode("");
      setErrors({});
      setCreated(null);
      setCopied(false);
      key.current = crypto.randomUUID();
    }
  }, [open]);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    const errs: typeof errors = {};
    const target = normalizeUrl(url);
    try {
      const u = new URL(target);
      if (u.protocol !== "http:" && u.protocol !== "https:") errs.url = "Use an http or https link.";
    } catch {
      errs.url = "Enter a valid URL.";
    }
    if (target.length > 2048) errs.url = "That URL is too long (2,048 characters max).";
    if (code && !CODE_RE.test(code))
      errs.code = "Use 4–32 letters or digits. 0, 1, I, L and O aren't allowed.";
    setErrors(errs);
    if (errs.url || errs.code) return;

    try {
      const link = await create.mutateAsync({ targetUrl: target, customCode: code || undefined, key: key.current });
      setCreated(link);
      void copy(shortUrl(link.shortCode)).then((ok) => ok && setCopied(true));
    } catch (err) {
      const msg = errMessage(err);
      if (/code/i.test(msg)) setErrors({ code: msg });
      else setErrors({ url: msg });
    }
  }

  const full = created ? shortUrl(created.shortCode) : "";

  return (
    <Modal open={open} onClose={onClose} title={created ? "Link created" : "New link"}>
      {created ? (
        <div className="space-y-5">
          <div className="rounded-xl border border-signal/40 bg-signal/10 p-4">
            <p className="break-all font-mono text-[15px] text-text">{stripProtocol(full)}</p>
            <p className="mt-1.5 truncate text-[13px] text-muted">→ {created.targetUrl}</p>
          </div>
          <div className="flex gap-2">
            <Button
              className="flex-1"
              onClick={async () => {
                if (await copy(full)) {
                  setCopied(true);
                  toast.success("Copied");
                }
              }}
            >
              {copied ? <Check className="size-4" /> : <Copy className="size-4" />}
              {copied ? "Copied" : "Copy link"}
            </Button>
            <Button variant="outline" onClick={() => onQr(created)}>
              <QrCode className="size-4" />
              QR code
            </Button>
          </div>
          <Button variant="ghost" className="w-full" onClick={onClose}>
            Done
          </Button>
        </div>
      ) : (
        <form onSubmit={submit} noValidate className="space-y-4">
          <Field
            label="Destination URL"
            value={url}
            onChange={(e) => setUrl(e.target.value)}
            placeholder="https://example.com/a/very/long/path"
            error={errors.url}
            inputMode="url"
            autoCapitalize="off"
            spellCheck={false}
          />
          <Field
            label="Custom code (optional)"
            value={code}
            onChange={(e) => setCode(e.target.value.trim())}
            placeholder="launch"
            prefix="/"
            error={errors.code}
            hint="Leave empty to get a random 7-character code."
            autoCapitalize="off"
            spellCheck={false}
          />
          <Button type="submit" size="lg" loading={create.isPending} className="w-full">
            Create link
          </Button>
        </form>
      )}
    </Modal>
  );
}
