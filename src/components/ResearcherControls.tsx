"use client";

import { Field } from "./Field";
import { useActionState, useState, useTransition } from "react";
import type { ProjectFormState, ResetState } from "@/app/r/actions";
import { DEFAULT_PRIMER, RESEARCHER_CONSENT_CONFIRMATION } from "@/lib/gram/copy";

type ProjectAction = (s: ProjectFormState, fd: FormData) => Promise<ProjectFormState>;

export function ProjectForm({
  action,
  initial,
  isNew,
}: {
  action: ProjectAction;
  initial?: { name: string; primer: string };
  isNew?: boolean;
}) {
  const [state, run, pending] = useActionState(action, undefined);
  return (
    <form action={run} className="stack">
      <Field label="Project name">
        <input name="name" required maxLength={120} defaultValue={initial?.name} placeholder="e.g. Starting at the agency" />
      </Field>
      <Field label="Primer" hint="Every Interviewee in this Project sees this at the top of their Gram while they fill it in.">
        <textarea name="primer" required maxLength={1200} defaultValue={initial?.primer ?? DEFAULT_PRIMER} />
      </Field>
      {isNew && (
        <label className="check"><input type="checkbox" name="consent" required /><span>{RESEARCHER_CONSENT_CONFIRMATION}</span></label>
      )}
      {state?.error && <p className="error" role="alert">{state.error}</p>}
      {state?.saved && <p className="small" role="status">Saved.</p>}
      <div className="row">
        <button className="btn primary" disabled={pending}>{pending ? "Saving…" : isNew ? "Create Project" : "Save changes"}</button>
      </div>
    </form>
  );
}

export function CopyField({ value, label }: { value: string; label: string }) {
  const [copied, setCopied] = useState(false);
  return (
    <div className="row" style={{ flexWrap: "nowrap" }}>
      <input className="input mono small" readOnly value={value} aria-label={label} onFocus={(e) => e.currentTarget.select()} />
      <button
        type="button"
        className="btn"
        onClick={async () => {
          try {
            await navigator.clipboard.writeText(value);
            setCopied(true);
            setTimeout(() => setCopied(false), 2000);
          } catch {
            /* the field stays selectable */
          }
        }}
      >
        {copied ? "Copied" : "Copy"}
      </button>
    </div>
  );
}

export function ReplaceInviteButton({ action }: { action: () => Promise<void> }) {
  const [confirming, setConfirming] = useState(false);
  const [pending, start] = useTransition();
  if (!confirming)
    return <button type="button" className="btn quiet small" onClick={() => setConfirming(true)}>Replace link…</button>;
  return (
    <span className="row small">
      The current link will stop working.
      <button type="button" className="btn small danger" disabled={pending} onClick={() => start(async () => { await action(); setConfirming(false); })}>
        Replace link
      </button>
      <button type="button" className="btn quiet small" onClick={() => setConfirming(false)}>Cancel</button>
    </span>
  );
}

export function ResetPasswordButton({ action, name }: { action: () => Promise<ResetState>; name: string }) {
  const [result, setResult] = useState<ResetState>();
  const [confirming, setConfirming] = useState(false);
  const [pending, start] = useTransition();
  if (result?.temporary)
    return (
      <div className="stack small" style={{ gap: 4 }}>
        <span>Temporary password for {name} (shown once):</span>
        <CopyField value={result.temporary} label={`Temporary password for ${name}`} />
        <span className="muted">They&apos;ll choose their own when they sign in.</span>
      </div>
    );
  if (result?.error) return <span className="error">{result.error}</span>;
  if (!confirming) return <button type="button" className="btn small" onClick={() => setConfirming(true)}>Reset password</button>;
  return (
    <span className="row small">
      Sign {name} out and give them a temporary password?
      <button type="button" className="btn small primary" disabled={pending} onClick={() => start(async () => setResult(await action()))}>
        Reset
      </button>
      <button type="button" className="btn quiet small" onClick={() => setConfirming(false)}>Cancel</button>
    </span>
  );
}

export function DeleteGramButton({ action, name }: { action: () => Promise<void>; name: string }) {
  const [confirming, setConfirming] = useState(false);
  const [pending, start] = useTransition();
  if (!confirming) return <button type="button" className="btn small quiet" onClick={() => setConfirming(true)}>Delete…</button>;
  return (
    <span className="row small">
      Delete {name}&apos;s Gram and remove them from this Project? This can&apos;t be undone.
      <button type="button" className="btn small danger" disabled={pending} onClick={() => start(() => action())}>Delete</button>
      <button type="button" className="btn quiet small" onClick={() => setConfirming(false)}>Cancel</button>
    </span>
  );
}
