import Link from "next/link";

export default function NotFound() {
  return (
    <main className="grid min-h-dvh place-items-center px-6 text-center">
      <div>
        <p className="font-mono text-sm text-muted">404</p>
        <h1 className="mt-2 text-3xl font-semibold tracking-tight">This page doesn&apos;t exist</h1>
        <p className="mt-2 text-muted">The link may be broken, or the page was moved.</p>
        <Link href="/" className="mt-6 inline-flex h-10 items-center rounded-lg bg-signal px-4 text-sm font-medium text-white">
          Back to home
        </Link>
      </div>
    </main>
  );
}
