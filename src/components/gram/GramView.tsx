"use client";

import { useState } from "react";
import { ExportButton } from "@/components/ExportDialog";
import type { GramDoc } from "@/lib/gram/types";
import { GramBoard } from "./GramBoard";

/** A completed Gram, read-only, as the Researcher sees it. */
export function GramView({ projectName, primer, name, anonName, color, doneAt, doc }: {
  projectName: string; primer: string; name: string; anonName: string; color: string; doneAt: string | null; doc: GramDoc;
}) {
  // The Researcher can lay a curve over any Gram. This only changes their view and export; the Gram is not touched.
  const [curve, setCurve] = useState(doc.curveOn);
  const enoughPins = doc.stickies.length >= 2;
  const today = new Date().toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" });
  return (
    <div className="stack">
      <div className="row">
        <h1>{name}&apos;s Gram</h1>
        <span className="spacer" />
        <label className="check" style={{ alignItems: "center" }} title={enoughPins ? undefined : "A curve needs at least two Stickies"}>
          <input type="checkbox" checked={curve && enoughPins} disabled={!enoughPins} onChange={(e) => setCurve(e.target.checked)} /> Show curve
        </label>
        <ExportButton
          items={[{
            key: "gram", label: `${name}'s Gram`, anonAllowed: true,
            fileBase: (a) => `${a ? anonName : name} gram`,
            build: (a) => ({
              kind: "gram", title: `${a ? anonName : name}'s Gram`, subtitle: `${projectName} · Starts: "${doc.startLabel || "—"}"`,
              anon: a, exportedOn: today, primer, startLabel: doc.startLabel, stickies: doc.stickies,
              curveOn: curve && enoughPins, pinsOnly: doc.pinsOnly, color,
            }),
          }]}
        />
      </div>
      <p className="small muted">
        Starts: &quot;{doc.startLabel || "—"}&quot;{doneAt && <> · Done {new Date(doneAt).toLocaleString("en-GB", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" })}</>}
      </p>
      <GramBoard {...doc} curveOn={curve && enoughPins} stickies={doc.stickies.map((s) => ({ ...s, hidden: false }))} pinsOnly={false} color={color} label={`${name}'s Gram`} />
      <p className="small muted">Every note is shown here, including any they hid. Exports keep hidden notes hidden, as they left them.
        {curve !== doc.curveOn && <> They {doc.curveOn ? "had the curve on" : "left the curve off"}; your choice here changes only your view and export.</>}</p>
    </div>
  );
}
