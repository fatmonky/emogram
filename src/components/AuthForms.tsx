"use client";

import { Field } from "./Field";
import { useActionState } from "react";
import type { FormState } from "@/app/(auth)/actions";

type Action = (state: FormState, fd: FormData) => Promise<FormState>;

function Err({ state }: { state: FormState }) {
  return state?.error ? <p className="error" role="alert">{state.error}</p> : null;
}

export function SignInForm({ action }: { action: Action }) {
  const [state, run, pending] = useActionState(action, undefined);
  return (
    <form action={run} className="stack">
      <Field label="Username">
        <input name="username" autoComplete="username" required defaultValue={state?.values?.username} />
      </Field>
      <Field label="Password">
        <input name="password" type="password" autoComplete="current-password" required />
      </Field>
      <Err state={state} />
      <button className="btn primary" disabled={pending}>{pending ? "Signing in…" : "Sign in"}</button>
    </form>
  );
}

export function PasswordForm({ action, temporary }: { action: Action; temporary: boolean }) {
  const [state, run, pending] = useActionState(action, undefined);
  return (
    <form action={run} className="stack">
      <Field label={temporary ? "Temporary password" : "Current password"}>
        <input name="current" type="password" autoComplete="current-password" required />
      </Field>
      <Field label="New password" hint="At least 10 characters.">
        <input name="password" type="password" autoComplete="new-password" minLength={10} required />
      </Field>
      <Field label="New password again">
        <input name="confirm" type="password" autoComplete="new-password" required />
      </Field>
      <Err state={state} />
      <button className="btn primary" disabled={pending}>{pending ? "Saving…" : "Save new password"}</button>
    </form>
  );
}

function Consent({ points }: { points: string[] }) {
  return (
    <div className="stack">
      <ul className="plain small">{points.map((p) => <li key={p}>{p}</li>)}</ul>
      <label className="check"><input type="checkbox" name="consent" required />
        <span>I&apos;ve read this and agree to take part using Emogram.</span>
      </label>
    </div>
  );
}

export function JoinNewForm({ action, consent }: { action: Action; consent: string[] }) {
  const [state, run, pending] = useActionState(action, undefined);
  return (
    <form action={run} className="stack">
      <Field label="Your name" hint="Your Researcher sees this next to your Gram.">
        <input name="displayName" autoComplete="name" required maxLength={80} defaultValue={state?.values?.displayName} />
      </Field>
      <Field label="Choose a username" hint="3 to 32 characters: letters, numbers, dots, dashes or underscores.">
        <input name="username" autoComplete="username" required defaultValue={state?.values?.username} />
      </Field>
      <Field label="Choose a password" hint="At least 10 characters. If you forget it, your Researcher can reset it.">
        <input name="password" type="password" autoComplete="new-password" minLength={10} required />
      </Field>
      <Field label="Password again">
        <input name="confirm" type="password" autoComplete="new-password" required />
      </Field>
      <Consent points={consent} />
      <Err state={state} />
      <button className="btn primary" disabled={pending}>{pending ? "Joining…" : "Create account and join"}</button>
    </form>
  );
}

export function JoinExistingForm({ action, consent }: { action: Action; consent: string[] }) {
  const [state, run, pending] = useActionState(action, undefined);
  return (
    <form action={run} className="stack">
      <Field label="Username">
        <input name="username" autoComplete="username" required defaultValue={state?.values?.username} />
      </Field>
      <Field label="Password">
        <input name="password" type="password" autoComplete="current-password" required />
      </Field>
      <Consent points={consent} />
      <Err state={state} />
      <button className="btn" disabled={pending}>{pending ? "Joining…" : "Sign in and join"}</button>
    </form>
  );
}

export function JoinSignedInForm({ action, consent, name }: { action: Action; consent: string[]; name: string }) {
  const [state, run, pending] = useActionState(action, undefined);
  return (
    <form action={run} className="stack">
      <p>You&apos;re signed in as <strong>{name}</strong>.</p>
      <Consent points={consent} />
      <Err state={state} />
      <button className="btn primary" disabled={pending}>{pending ? "Joining…" : "Join this Project"}</button>
    </form>
  );
}
