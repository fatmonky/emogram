"use client";

import { useState, useTransition } from "react";
import { setStickyColor } from "@/app/r/actions";
import { ExportButton } from "@/components/ExportDialog";
import { StickyColorPicker } from "@/components/StickyColorPicker";
import { DEFAULT_STICKY_COLOR, withStickyColor, type StickyColor, type StickyColorMap } from "@/lib/gram/stickyColors";
import type { GramDoc } from "@/lib/gram/types";
import { GramBoard } from "./GramBoard";

/** A completed Gram, read-only, as the Researcher sees it. */
export function GramView({ projectId, gramId, projectName, primer, name, anonName, color, doneAt, doc, stickyColors }: {
  projectId: string; gramId: string; projectName: string; primer: string; name: string; anonName: string; color: string;
  doneAt: string | null; doc: GramDoc; stickyColors: StickyColorMap;
}) {
  // The Researcher can lay a curve over any Gram. This only changes their view and export; the Gram is not touched.
  const [curve, setCurve] = useState(doc.curveOn);
  const enoughPins = doc.stickies.length >= 2;
  // Colours are the Researcher's own coding of the Gram; the Interviewee never sees them.
  const [colors, setColors] = useState(stickyColors);
  const [picked, setPicked] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [, startTransition] = useTransition();
  const pickedSticky = doc.stickies.find((s) => s.id === picked) ?? null;

  function recolour(id: string, c: StickyColor) {
    const before = colors;
    setColors(withStickyColor(colors, id, c));
    setError(null);
    startTransition(async () => {
      const res = await setStickyColor(projectId, gramId, id, c);
      if ("error" in res) {
        setColors(before);
        setError(res.error ?? "Couldn't save the colour.");
      }
    });
  }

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
              curveOn: curve && enoughPins, pinsOnly: doc.pinsOnly, color, stickyColors: colors,
            }),
          }]}
        />
      </div>
      <p className="small muted">
        Starts: &quot;{doc.startLabel || "—"}&quot;{doneAt && <> · Done {new Date(doneAt).toLocaleString("en-GB", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" })}</>}
      </p>
      <div className="colour-bar" aria-live="polite">
        {pickedSticky ? (
          <>
            <span className="small">Colour for <strong>&ldquo;{clip(pickedSticky.text.trim() || "(empty Sticky)")}&rdquo;</strong></span>
            <StickyColorPicker value={colors[pickedSticky.id] ?? DEFAULT_STICKY_COLOR} onChange={(c) => recolour(pickedSticky.id, c)} />
            <button type="button" className="btn quiet small" onClick={() => setPicked(null)}>Done</button>
          </>
        ) : (
          <span className="small muted">Click a Sticky to colour it, e.g. to mark themes. Only you see these colours, and exports from here include them.</span>
        )}
        {error && <span className="error small" role="alert">{error}</span>}
      </div>
      <GramBoard
        {...doc}
        curveOn={curve && enoughPins}
        stickies={doc.stickies.map((s) => ({ ...s, hidden: false }))}
        pinsOnly={false}
        color={color}
        label={`${name}'s Gram`}
        noteColors={colors}
        picked={picked}
        onPick={setPicked}
      />
      <p className="small muted">Every note is shown here, including any they hid. Exports keep hidden notes hidden, as they left them.
        {curve !== doc.curveOn && <> They {doc.curveOn ? "had the curve on" : "left the curve off"}; your choice here changes only your view and export.</>}</p>
    </div>
  );
}

const clip = (t: string) => (t.length > 48 ? t.slice(0, 47) + "…" : t);
