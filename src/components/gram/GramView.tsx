"use client";

import { ExportButton } from "@/components/ExportDialog";
import type { GramDoc } from "@/lib/gram/types";
import { GramBoard } from "./GramBoard";

/** A completed Gram, read-only, as the Researcher sees it. */
export function GramView({ projectName, primer, name, anonName, color, doneAt, doc }: {
  projectName: string; primer: string; name: string; anonName: string; color: string; doneAt: string | null; doc: GramDoc;
}) {
  const today = new Date().toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" });
  return (
    <div className="stack">
      <div className="row">
        <h1>{name}&apos;s Gram</h1>
        <span className="spacer" />
        <ExportButton
          items={[{
            key: "gram", label: `${name}'s Gram`, anonAllowed: true,
            fileBase: (a) => `${a ? anonName : name} gram`,
            build: (a) => ({
              kind: "gram", title: `${a ? anonName : name}'s Gram`, subtitle: `${projectName} · Starts: "${doc.startLabel || "—"}"`,
              anon: a, exportedOn: today, primer, startLabel: doc.startLabel, stickies: doc.stickies,
              curveOn: doc.curveOn, pinsOnly: doc.pinsOnly, color,
            }),
          }]}
        />
      </div>
      <p className="small muted">
        Starts: &quot;{doc.startLabel || "—"}&quot;{doneAt && <> · Done {new Date(doneAt).toLocaleString("en-GB", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" })}</>}
      </p>
      <GramBoard {...doc} stickies={doc.stickies.map((s) => ({ ...s, hidden: false }))} pinsOnly={false} color={color} label={`${name}'s Gram`} />
      <p className="small muted">Every note is shown here, including any they hid. Exports keep hidden notes hidden, as they left them.</p>
    </div>
  );
}
