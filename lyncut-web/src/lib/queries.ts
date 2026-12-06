"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { ApiError, links, type Link } from "./api";

export const LINKS_KEY = ["links"] as const;

/** Loads every page of the user's links (cursor pagination, capped at 1,000). */
export function useLinks() {
  return useQuery({
    queryKey: LINKS_KEY,
    queryFn: async (): Promise<Link[]> => {
      const all: Link[] = [];
      let cursor: string | undefined;
      for (let page = 0; page < 10; page++) {
        const res = await links.list(cursor, 100);
        all.push(...res.items);
        if (!res.nextCursor) break;
        cursor = res.nextCursor;
      }
      return all;
    },
  });
}

export function errMessage(err: unknown) {
  if (err instanceof ApiError) {
    if (err.status === 429) return `Slow down. Try again in ${err.retryAfter ?? 30}s.`;
    return err.message;
  }
  return "Something went wrong.";
}

export function useCreateLink() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (v: { targetUrl: string; customCode?: string | undefined; key: string }) =>
      links.create(v.targetUrl, v.customCode, v.key),
    onSuccess: () => qc.invalidateQueries({ queryKey: LINKS_KEY }),
  });
}

export function useUpdateLink() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (v: { shortCode: string; targetUrl: string }) => links.update(v.shortCode, v.targetUrl),
    onSuccess: () => {
      toast.success("Destination updated");
      return qc.invalidateQueries({ queryKey: LINKS_KEY });
    },
    onError: (e) => toast.error(errMessage(e)),
  });
}

export function useToggleLink() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (v: { shortCode: string; isActive: boolean }) => links.setActive(v.shortCode, v.isActive),
    onMutate: async (v) => {
      await qc.cancelQueries({ queryKey: LINKS_KEY });
      const prev = qc.getQueryData<Link[]>(LINKS_KEY);
      qc.setQueryData<Link[]>(LINKS_KEY, (old) =>
        old?.map((l) => (l.shortCode === v.shortCode ? { ...l, isActive: v.isActive } : l)),
      );
      return { prev };
    },
    onError: (e, _v, ctx) => {
      if (ctx?.prev) qc.setQueryData(LINKS_KEY, ctx.prev);
      toast.error(errMessage(e));
    },
    onSettled: () => qc.invalidateQueries({ queryKey: LINKS_KEY }),
  });
}

export function useDeleteLink() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (shortCode: string) => links.remove(shortCode),
    onSuccess: () => {
      toast.success("Link deleted");
      return qc.invalidateQueries({ queryKey: LINKS_KEY });
    },
    onError: (e) => toast.error(errMessage(e)),
  });
}
