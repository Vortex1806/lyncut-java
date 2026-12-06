"use client";

import { Eye, EyeOff } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { ApiError, login, signup } from "@/lib/api";
import { useSession } from "@/lib/hooks";
import { Logo } from "./logo";
import { Trace } from "./trace";
import { Button, Field } from "./ui";

type Mode = "login" | "signup";

export function AuthForm({ mode }: { mode: Mode }) {
  const router = useRouter();
  const session = useSession();
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [show, setShow] = useState(false);
  const [busy, setBusy] = useState(false);
  const [formError, setFormError] = useState<string>();
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  useEffect(() => {
    if (session) router.replace("/dashboard");
  }, [session, router]);

  const isSignup = mode === "signup";

  async function onSubmit(e: React.FormEvent) {
    e.preventDefault();
    setFormError(undefined);

    const errs: Record<string, string> = {};
    if (isSignup && !name.trim()) errs.name = "Enter your name.";
    if (!/^\S+@\S+\.\S+$/.test(email.trim())) errs.email = "Enter a valid email address.";
    if (isSignup && password.length < 8) errs.password = "Use at least 8 characters.";
    if (!isSignup && !password) errs.password = "Enter your password.";
    setFieldErrors(errs);
    if (Object.keys(errs).length) return;

    setBusy(true);
    try {
      if (isSignup) await signup(name.trim(), email.trim(), password);
      else await login(email.trim(), password);
      router.replace("/dashboard");
    } catch (err) {
      if (err instanceof ApiError) {
        if (err.status === 429)
          setFormError(`Too many attempts. Try again in ${err.retryAfter ?? 60} seconds.`);
        else if (err.code === "SERVER_ASLEEP")
          setFormError("The server is waking up. Give it a minute, then try again.");
        else setFormError(err.message);
      } else setFormError("Something went wrong. Try again.");
      setBusy(false);
    }
  }

  return (
    <div className="grid min-h-dvh lg:grid-cols-[minmax(0,1fr)_minmax(0,1.05fr)]">
      <main className="flex flex-col px-6 py-8 sm:px-12">
        <Logo />
        <div className="mx-auto flex w-full max-w-[380px] flex-1 flex-col justify-center py-12">
          <h1 className="text-[28px] font-semibold tracking-tight">
            {isSignup ? "Create your account" : "Welcome back"}
          </h1>
          <p className="mt-2 text-[15px] text-muted">
            {isSignup ? "Start shortening links in under a minute." : "Sign in to manage your links."}
          </p>

          <form onSubmit={onSubmit} noValidate className="mt-8 space-y-4">
            {isSignup && (
              <Field
                label="Name"
                autoComplete="name"
                value={name}
                onChange={(e) => setName(e.target.value)}
                error={fieldErrors.name}
                placeholder="Ada Lovelace"
              />
            )}
            <Field
              label="Email"
              type="email"
              autoComplete="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              error={fieldErrors.email}
              placeholder="you@company.com"
            />
            <Field
              label="Password"
              type={show ? "text" : "password"}
              autoComplete={isSignup ? "new-password" : "current-password"}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              error={fieldErrors.password}
              hint={isSignup ? "At least 8 characters." : undefined}
              right={
                <button
                  type="button"
                  onClick={() => setShow((s) => !s)}
                  aria-label={show ? "Hide password" : "Show password"}
                  className="mr-2 rounded-md p-1.5 text-muted hover:text-text"
                >
                  {show ? <EyeOff className="size-4" /> : <Eye className="size-4" />}
                </button>
              }
            />

            {formError && (
              <div role="alert" className="rounded-lg border border-danger/30 bg-danger/10 px-3.5 py-2.5 text-sm text-danger">
                {formError}
              </div>
            )}

            <Button type="submit" size="lg" loading={busy} className="w-full">
              {isSignup ? "Create account" : "Sign in"}
            </Button>
          </form>

          <p className="mt-6 text-sm text-muted">
            {isSignup ? "Already have an account? " : "New to LynCut? "}
            <Link href={isSignup ? "/login" : "/signup"} className="font-medium text-signal-soft hover:underline">
              {isSignup ? "Sign in" : "Create an account"}
            </Link>
          </p>
        </div>
      </main>

      <aside className="bg-dots relative hidden overflow-hidden border-l border-line lg:flex lg:flex-col lg:justify-center lg:px-16">
        <div className="pointer-events-none absolute -right-40 -top-40 size-[520px] rounded-full bg-signal/20 blur-[120px]" />
        <div className="pointer-events-none absolute -bottom-48 left-0 size-[420px] rounded-full bg-trace/10 blur-[120px]" />
        <div className="relative">
          <Trace />
          <p className="mx-auto mt-12 max-w-sm text-center text-[15px] leading-relaxed text-soft">
            Paste the long one. Share the short one. Pick your own code, switch a link off, and see how many people used it.
          </p>
        </div>
      </aside>
    </div>
  );
}
