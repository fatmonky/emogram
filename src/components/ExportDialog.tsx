"use client";

import { useMemo, useRef, useState } from "react";
import { Field } from "@/components/Field";
import { canvasMeasure, downloadBlob, renderExport, svgDataUrl, type ExportFormat } from "@/lib/export/browser";
import { buildExportSvg, exportFileName, type ExportInput } from "@/lib/export/svg";

export type Exportable = {
  key: string;
  label: string;
  /** Whether a name-free version makes sense (not for an Interviewee's own Gram). */
  anonAllowed: boolean;
  fileBase: (anon: boolean) => string;
  build: (anon: boolean) => ExportInput;
};

const FORMATS: ExportFormat[] = ["png", "jpg", "svg", "pdf"];

export function ExportButton({ items, initialKey, className = "btn" }: { items: Exportable[]; initialKey?: string; className?: string }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [open, setOpen] = useState(false);
  return (
    <>
      <button
        type="button"
        className={className}
        onClick={() => {
          setOpen(true);
          requestAnimationFrame(() => dialog.current?.showModal());
        }}
      >
        Export
      </button>
      <dialog ref={dialog} className="exp" onClose={() => setOpen(false)} aria-labelledby="exp-title">
        {open && <ExportBody items={items} initialKey={initialKey ?? items[0]?.key} onClose={() => dialog.current?.close()} />}
      </dialog>
    </>
  );
}

function ExportBody({ items, initialKey, onClose }: { items: Exportable[]; initialKey?: string; onClose: () => void }) {
  const [key, setKey] = useState(initialKey);
  const [format, setFormat] = useState<ExportFormat>("png");
  const [anonWanted, setAnon] = useState(false);
  const [status, setStatus] = useState("");
  const [busy, setBusy] = useState(false);
  const item = items.find((i) => i.key === key) ?? items[0];
  const anon = anonWanted && item.anonAllowed;
  const svg = useMemo(() => buildExportSvg(item.build(anon), canvasMeasure), [item, anon]);
  const filename = exportFileName(item.fileBase(anon), anon, format);

  async function save() {
    setBusy(true);
    setStatus("Preparing the file…");
    try {
      downloadBlob(await renderExport(svg, format), filename);
      setStatus(`Saved ${filename}`);
    } catch {
      setStatus("Something went wrong making the file. Try another format.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="exp-wrap">
      <div className="exp-head">
        <h2 id="exp-title">Export</h2>
        <button type="button" className="btn quiet" onClick={onClose}>Close</button>
      </div>
      <div className="exp-body">
        {/* eslint-disable-next-line @next/next/no-img-element */}
        <img className="exp-preview" src={svgDataUrl(svg)} alt="Preview of the exported image" />
        <div className="stack">
          {items.length > 1 && (
            <Field label="What to export">
              <select value={item.key} onChange={(e) => setKey(e.target.value)}>
                {items.map((i) => <option key={i.key} value={i.key}>{i.label}</option>)}
              </select>
            </Field>
          )}
          <fieldset className="fmt">
            <legend>Format</legend>
            {FORMATS.map((f) => (
              <label key={f}>
                <input type="radio" name="exp-fmt" value={f} checked={format === f} onChange={() => setFormat(f)} />
                <span>{f.toUpperCase()}</span>
              </label>
            ))}
          </fieldset>
          {item.anonAllowed && (
            <label className="check">
              <input type="checkbox" checked={anonWanted} onChange={(e) => setAnon(e.target.checked)} />
              <span>Remove names, for sharing with a client</span>
            </label>
          )}
          <p className="small muted mono" style={{ overflowWrap: "anywhere" }}>{filename}</p>
          <button type="button" className="btn primary" disabled={busy} onClick={save}>Save file</button>
          <p className="small" role="status">{status}</p>
          <p className="small muted">
            Exports match the screen: hidden notes stay hidden, and the curve appears only once it&apos;s drawn. A PDF is a
            picture on an A4 page. Very long notes are cut off with &quot;…&quot;.
          </p>
        </div>
      </div>
    </div>
  );
}
