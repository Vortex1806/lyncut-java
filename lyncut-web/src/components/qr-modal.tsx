"use client";

import QRCode from "qrcode";
import { useEffect, useState } from "react";
import { Download } from "lucide-react";
import { shortUrl, type Link } from "@/lib/api";
import { stripProtocol } from "@/lib/utils";
import { Button, Modal } from "./ui";

export function QrModal({ link, onClose }: { link: Link | null; onClose: () => void }) {
  const [png, setPng] = useState<string>();

  useEffect(() => {
    setPng(undefined);
    if (!link) return;
    let live = true;
    QRCode.toDataURL(shortUrl(link.shortCode), {
      width: 640,
      margin: 2,
      errorCorrectionLevel: "M",
      color: { dark: "#07070b", light: "#ffffff" },
    }).then((d) => live && setPng(d));
    return () => {
      live = false;
    };
  }, [link]);

  return (
    <Modal open={!!link} onClose={onClose} title="QR code">
      {link && (
        <div className="space-y-4">
          <div className="mx-auto grid size-64 place-items-center overflow-hidden rounded-xl bg-white">
            {png ? (
              // eslint-disable-next-line @next/next/no-img-element
              <img src={png} alt={`QR code for ${shortUrl(link.shortCode)}`} className="size-full" />
            ) : (
              <div className="skeleton size-full" />
            )}
          </div>
          <p className="break-all text-center font-mono text-sm text-soft">{stripProtocol(shortUrl(link.shortCode))}</p>
          <a href={png} download={`lyncut-${link.shortCode}.png`} className={png ? "" : "pointer-events-none"}>
            <Button className="w-full" disabled={!png}>
              <Download className="size-4" />
              Download PNG
            </Button>
          </a>
        </div>
      )}
    </Modal>
  );
}
