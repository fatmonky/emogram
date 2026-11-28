"use client";

import { cloneElement, useId, type ReactElement } from "react";

/** A labelled form control with an optional hint that's linked by aria-describedby, not part of the label. */
export function Field({ label, hint, className = "field", children }: {
  label: string;
  hint?: string;
  className?: string;
  children: ReactElement<{ id?: string; "aria-describedby"?: string }>;
}) {
  const id = useId();
  return (
    <div className={className}>
      <label htmlFor={id}>{label}</label>
      {cloneElement(children, { id, "aria-describedby": hint ? `${id}-hint` : undefined })}
      {hint && <small id={`${id}-hint`}>{hint}</small>}
    </div>
  );
}
