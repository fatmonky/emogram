"use client";

import { useCallback, useEffect, useLayoutEffect, useRef, useState, useTransition } from "react";
import { leaveProject, markDone, markWalkthroughSeen, reopen } from "@/app/g/actions";
import { ExportButton } from "@/components/ExportDialog";
import { Field } from "@/components/Field";
import { CHART, DEFAULT_STICKY, defaultOffset } from "@/lib/gram/geometry";
import type { GramDoc, Sticky } from "@/lib/gram/types";
import { MAX_STICKIES } from "@/lib/gram/types";
import { sizeToFit } from "./fitFont";
import { GramBoard, type BoardEdit, type BoardHandle } from "./GramBoard";
import { Walkthrough } from "./Walkthrough";

type SaveState = "saved" | "pending" | "saving" | "error";

type Props = {
  projectId: string;
  projectName: string;
  researcherName: string;
  primer: string;
  initial: GramDoc;
  initialStatus: "draft" | "done";
  showWalkthrough: boolean;
};

const newId = () => (crypto.randomUUID?.() ?? Math.random().toString(36).slice(2)).slice(0, 36);

export function GramEditor({ projectId, projectName, researcherName, primer, initial, initialStatus, showWalkthrough }: Props) {
  const [doc, setDoc] = useState<GramDoc>(initial);
  const [status, setStatus] = useState(initialStatus);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [save, setSave] = useState<SaveState>("saved");
  const [drawKey, setDrawKey] = useState(0);
  const [walkthrough, setWalkthrough] = useState(showWalkthrough);
  const [confirmDone, setConfirmDone] = useState(false);
  const [pending, startTransition] = useTransition();
  const board = useRef<BoardHandle>(null);
  const editable = status === "draft";

  // ---------- autosave ----------
  const docRef = useRef(doc);
  const version = useRef(0);
  const saved = useRef(0);
  const first = useRef(true);
  const retry = useRef<ReturnType<typeof setTimeout>>(undefined);
  const flushRef = useRef<() => Promise<boolean>>(async () => true);

  useLayoutEffect(() => {
    docRef.current = doc;
  }, [doc]);

  useEffect(() => {
    flushRef.current = async () => {
      const v = version.current;
      if (v === saved.current) return true;
      setSave("saving");
      try {
        const res = await fetch(`/api/grams/${projectId}`, {
          method: "PUT",
          headers: { "content-type": "application/json" },
          body: JSON.stringify(docRef.current),
          keepalive: true,
        });
        if (!res.ok) throw new Error(String(res.status));
        saved.current = Math.max(saved.current, v);
        setSave(version.current === saved.current ? "saved" : "pending");
        return true;
      } catch {
        setSave("error");
        clearTimeout(retry.current);
        retry.current = setTimeout(() => void flushRef.current(), 4000);
        return false;
      }
    };
  }, [projectId]);
  const flush = useCallback(() => flushRef.current(), []);

  useEffect(() => {
    if (first.current) {
      first.current = false;
      return;
    }
    version.current++;
    setSave("pending");
    const t = setTimeout(() => void flush(), 700);
    return () => clearTimeout(t);
  }, [doc, flush]);

  useEffect(() => {
    const warn = (e: BeforeUnloadEvent) => {
      if (version.current !== saved.current) e.preventDefault();
    };
    addEventListener("beforeunload", warn);
    return () => removeEventListener("beforeunload", warn);
  }, []);

  // ---------- editing ----------
  const setStickies = (f: (s: Sticky[]) => Sticky[]) => setDoc((d) => ({ ...d, stickies: f(d.stickies) }));
  const topZ = () => doc.stickies.reduce((m, s) => Math.max(m, s.z), 0) + 1;

  const create = (u: number, v: number) => {
    if (doc.stickies.length >= MAX_STICKIES) return;
    const { w, h } = DEFAULT_STICKY;
    const s: Sticky = { id: newId(), u, v, text: "", w, h, ...defaultOffset(u, v, w, h), hidden: false, z: topZ() };
    setStickies((all) => [...all, s]);
    setSelectedId(s.id);
  };

  const edit: BoardEdit | undefined = editable
    ? {
        selectedId,
        select: (id) => {
          if (id) setStickies((all) => all.map((s) => (s.id === id ? { ...s, z: topZ() } : s)));
          setSelectedId(id);
        },
        update: (id, patch) => setStickies((all) => all.map((s) => (s.id === id ? { ...s, ...patch } : s))),
        create,
        remove: (id) => {
          setStickies((all) => all.filter((s) => s.id !== id));
          setSelectedId(null);
        },
        hide: (id) => {
          setStickies((all) => all.map((s) => (s.id === id ? { ...s, hidden: true } : s)));
          setSelectedId(null);
        },
        fitToText: (id, scale) => {
          const s = doc.stickies.find((x) => x.id === id);
          if (!s) return;
          const size = sizeToFit(s.text, s, { maxW: Math.min(560, CHART.W - 8), maxH: Math.min(460, CHART.H - 8) }, scale);
          setStickies((all) => all.map((x) => (x.id === id ? { ...x, ...size } : x)));
        },
      }
    : undefined;

  // "+ Sticky": drag onto the chart, or press to add one after the last note.
  const src = useRef<{ x0: number; y0: number; moved: boolean; ghost?: HTMLDivElement } | null>(null);
  const addNext = () => create(Math.min(1, doc.stickies.reduce((m, s) => Math.max(m, s.u), -0.12) + 0.12), 0);

  async function finish() {
    setSelectedId(null);
    if (!(await flush())) return;
    startTransition(async () => {
      await markDone(projectId);
      setStatus("done");
      setConfirmDone(false);
    });
  }

  const exportButton = (
    <ExportButton
      items={[{
        key: "mine",
        label: "My Gram",
        anonAllowed: false,
        fileBase: () => "my-gram",
        build: () => ({
          kind: "gram", title: "My Gram", subtitle: `${projectName} · Starts: "${doc.startLabel || "—"}"`, anon: false,
          exportedOn: new Date().toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" }),
          primer, startLabel: doc.startLabel, stickies: doc.stickies, curveOn: doc.curveOn, pinsOnly: doc.pinsOnly, color: "#2346a8",
        }),
      }]}
    />
  );

  const saveText = { saved: "All changes saved", pending: "Saving…", saving: "Saving…", error: "Couldn't save. Retrying…" }[save];

  return (
    <div className="stack editor">
      <div className="primer">
        <div className="row">
          <span className="eyebrow">Primer · {projectName}</span>
        </div>
        <p>{primer}</p>
      </div>

      {status === "done" ? (
        <div className="notice row">
          <span>You&apos;ve finished. {researcherName} can now see your Gram.</span>
          <span className="spacer" />
          {exportButton}
          <button className="btn small" disabled={pending} onClick={() => startTransition(async () => { await reopen(projectId); setStatus("draft"); })}>
            Edit again
          </button>
        </div>
      ) : (
        <div className="toolbar row">
          <div
            className="source"
            role="button"
            tabIndex={0}
            aria-label="Add a Sticky. Drag it onto the chart, or press to add one."
            onPointerDown={(e) => {
              if (e.button > 0) return;
              src.current = { x0: e.clientX, y0: e.clientY, moved: false };
              e.currentTarget.setPointerCapture(e.pointerId);
              e.preventDefault();
            }}
            onPointerMove={(e) => {
              const d = src.current;
              if (!d || (!d.moved && Math.hypot(e.clientX - d.x0, e.clientY - d.y0) < 6)) return;
              d.moved = true;
              if (!d.ghost) {
                d.ghost = Object.assign(document.createElement("div"), { className: "ghost" });
                document.body.append(d.ghost);
              }
              d.ghost.style.left = e.clientX + "px";
              d.ghost.style.top = e.clientY - 60 + "px";
            }}
            onPointerUp={(e) => {
              const d = src.current;
              src.current = null;
              d?.ghost?.remove();
              if (!d) return;
              if (!d.moved) return addNext();
              const p = board.current?.toChart(e.clientX, e.clientY);
              if (p) create(p.u, p.v);
            }}
            onPointerCancel={() => {
              src.current?.ghost?.remove();
              src.current = null;
            }}
            onKeyDown={(e) => {
              if (e.key === "Enter" || e.key === " ") {
                e.preventDefault();
                addNext();
              }
            }}
          >
            ＋ Sticky
          </div>
          {doc.curveOn ? (
            <>
              <span className="small muted">The curve updates as you go.</span>
              <button className="btn quiet small" onClick={() => setDoc((d) => ({ ...d, curveOn: false }))}>Remove curve</button>
            </>
          ) : (
            <button className="btn primary" onClick={() => { setDoc((d) => ({ ...d, curveOn: true })); setDrawKey((k) => k + 1); }}>
              Draw my curve
            </button>
          )}
          <button className="btn" aria-pressed={doc.pinsOnly} onClick={() => setDoc((d) => ({ ...d, pinsOnly: !d.pinsOnly }))}>
            Pins only
          </button>
          <span className="spacer" />
          <span className={`small ${save === "error" ? "error" : "muted"}`} role="status">{saveText}</span>
          <button className="btn quiet" onClick={() => setWalkthrough(true)}>How it works</button>
          {exportButton}
          {confirmDone ? (
            <span className="row small confirm">
              {researcherName} will see your Gram with your name.
              <button className="btn small primary" disabled={pending} onClick={finish}>Yes, I&apos;m done</button>
              <button className="btn small quiet" onClick={() => setConfirmDone(false)}>Not yet</button>
            </span>
          ) : (
            <button className="btn primary" onClick={() => setConfirmDone(true)}>I&apos;m done</button>
          )}
        </div>
      )}

      {editable && (
        <p className="hint small muted">
          <strong>Click</strong> an empty spot to add a Sticky. <strong>Drag the pin</strong> to change when and how you felt.{" "}
          <strong>Drag the note</strong> to move it out of the way. Drag its corner to resize. Higher means happier.
        </p>
      )}

      <GramBoard
        ref={board}
        stickies={doc.stickies}
        curveOn={doc.curveOn}
        pinsOnly={doc.pinsOnly}
        startLabel={doc.startLabel}
        edit={edit}
        drawKey={drawKey}
        label="Your Gram"
      />

      <Field className="field start-field" label="Where your journey starts" hint="This labels the left edge of your Gram. The right edge is now.">
        <input
          value={doc.startLabel}
          maxLength={200}
          disabled={!editable}
          placeholder='For example "When I joined, March 2023"'
          onChange={(e) => setDoc((d) => ({ ...d, startLabel: e.target.value }))}
        />
      </Field>

      <LeaveProject projectId={projectId} projectName={projectName} />

      {walkthrough && (
        <Walkthrough
          onClose={() => {
            setWalkthrough(false);
            if (showWalkthrough) void markWalkthroughSeen(projectId);
          }}
        />
      )}
    </div>
  );
}

function LeaveProject({ projectId, projectName }: { projectId: string; projectName: string }) {
  const [open, setOpen] = useState(false);
  const [pending, start] = useTransition();
  return (
    <details className="leave" open={open} onToggle={(e) => setOpen(e.currentTarget.open)}>
      <summary className="small muted">Delete my Gram and leave this Project</summary>
      <div className="stack small" style={{ marginTop: 8 }}>
        <p>This deletes your Gram and takes you out of &quot;{projectName}&quot;. It can&apos;t be undone. Copies the Researcher has already exported aren&apos;t affected.</p>
        <div><button className="btn danger small" disabled={pending} onClick={() => start(() => leaveProject(projectId))}>Delete my Gram and leave</button></div>
      </div>
    </details>
  );
}
