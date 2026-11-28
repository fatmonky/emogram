"use client";

import { useEffect, useImperativeHandle, useLayoutEffect, useRef, useState, type Ref } from "react";
import { curvePath, makeCurve } from "@/lib/gram/curve";
import { CHART, boxRect, chartGeom as g, clamp, connectorEnd } from "@/lib/gram/geometry";
import { stickyVars, type StickyColorMap } from "@/lib/gram/stickyColors";
import type { Sticky } from "@/lib/gram/types";
import { fitFont } from "./fitFont";

export type BoardEdit = {
  selectedId: string | null;
  select: (id: string | null) => void;
  update: (id: string, patch: Partial<Sticky>) => void;
  create: (u: number, v: number) => void;
  remove: (id: string) => void;
  hide: (id: string) => void;
  fitToText: (id: string, scale: number) => void;
};

export type BoardHandle = {
  /** Chart position (u, v) under a screen point, or null if the point is off the chart. */
  toChart: (clientX: number, clientY: number) => { u: number; v: number } | null;
};

type Props = {
  stickies: readonly Sticky[];
  curveOn: boolean;
  pinsOnly: boolean;
  startLabel: string;
  color?: string;
  edit?: BoardEdit;
  /** Change this number to replay the curve-drawing animation. */
  drawKey?: number;
  /** Example mode: notes appear one by one, then the curve draws itself. */
  intro?: boolean;
  label?: string;
  ref?: Ref<BoardHandle>;
  /** Researcher's colours per Sticky. Left out, every Sticky is the default paper. */
  noteColors?: StickyColorMap;
  /** Read-only picking (Researcher): which Sticky is picked, and what happens on a click. */
  picked?: string | null;
  onPick?: (id: string | null) => void;
};

const INTRO_STEP = 450;

export function GramBoard({
  stickies, curveOn, pinsOnly, startLabel, color = "var(--ink)", edit, drawKey, intro, label, ref, noteColors, picked, onPick,
}: Props) {
  const wrap = useRef<HTMLDivElement>(null);
  const [scale, setScale] = useState(0);
  const drag = useRef<null | {
    role: "bg" | "pin" | "box" | "resize";
    id?: string;
    x0: number;
    y0: number;
    moved: boolean;
    s?: Sticky;
    r?: ReturnType<typeof boxRect>;
  }>(null);

  useLayoutEffect(() => {
    const el = wrap.current!;
    const ro = new ResizeObserver(() => setScale(el.clientWidth / CHART.W));
    ro.observe(el);
    setScale(el.clientWidth / CHART.W);
    return () => ro.disconnect();
  }, []);

  const toChartUnits = (clientX: number, clientY: number) => {
    const rect = wrap.current!.getBoundingClientRect();
    return { x: (clientX - rect.left) / scale, y: (clientY - rect.top) / scale, inside: clientX >= rect.left && clientX <= rect.right && clientY >= rect.top && clientY <= rect.bottom };
  };

  useImperativeHandle(ref, () => ({
    toChart: (cx, cy) => {
      if (!scale) return null;
      const p = toChartUnits(cx, cy);
      return p.inside ? { u: clamp(g.u(p.x), 0, 1), v: clamp(g.v(p.y), -1, 1) } : null;
    },
  }));

  const byId = (id: string) => stickies.find((s) => s.id === id);

  function onPointerDown(e: React.PointerEvent) {
    if (!edit || e.button > 0) return;
    const t = e.target as HTMLElement;
    if (t.closest(".tools")) return;
    const box = t.closest<HTMLElement>("[data-sticky]"), pin = t.closest<HTMLElement>("[data-pin]");
    const id = box?.dataset.sticky ?? pin?.dataset.pin;
    if (box && t.tagName === "TEXTAREA") return; // typing, placing the caret, scrolling
    const s = id ? byId(id) : undefined;
    const role = !s ? "bg" : t.dataset.role === "resize" ? "resize" : pin ? "pin" : "box";
    drag.current = { role, id: s?.id, x0: e.clientX, y0: e.clientY, moved: false, s, r: s ? boxRect(s) : undefined };
    wrap.current!.setPointerCapture(e.pointerId);
    e.preventDefault();
  }

  function onPointerMove(e: React.PointerEvent) {
    const d = drag.current;
    if (!d || !edit || !scale) return;
    const dxp = e.clientX - d.x0, dyp = e.clientY - d.y0;
    if (!d.moved && Math.hypot(dxp, dyp) < 6) return;
    d.moved = true;
    const dx = dxp / scale, dy = dyp / scale;
    const { s, r } = d;
    if (!s || !r) return;
    if (d.role === "pin") {
      // Move the moment; the note stays where it is.
      const u = clamp(s.u + dx / (g.r - g.l), 0, 1), v = clamp(s.v - (2 * dy) / (g.b - g.t), -1, 1);
      edit.update(s.id, { u, v, ox: r.bx - g.x(u), oy: r.by - g.y(v) });
    } else if (d.role === "box") {
      // Move only the note.
      const bx = clamp(r.bx + dx, 2, CHART.W - r.w - 2), by = clamp(r.by + dy, 2, CHART.H - r.h - 2);
      edit.update(s.id, { ox: bx - r.px, oy: by - r.py });
    } else if (d.role === "resize") {
      edit.update(s.id, { w: clamp(r.w + dx, 48, CHART.W - 4), h: clamp(r.h + dy, 34, CHART.H - 4) });
    }
  }

  function onPointerUp(e: React.PointerEvent) {
    const d = drag.current;
    drag.current = null;
    if (!d || !edit || d.moved) return;
    if (d.role === "bg") {
      if (edit.selectedId) return edit.select(null); // first click away closes the open note
      const p = toChartUnits(e.clientX, e.clientY);
      edit.create(clamp(g.u(p.x), 0, 1), clamp(g.v(p.y), -1, 1));
    } else if (d.id) {
      if (d.role === "pin" && d.s?.hidden) edit.update(d.id, { hidden: false }); // clicking a hidden note's pin brings it back
      edit.select(d.id);
    }
  }

  const curve = curveOn ? makeCurve(stickies) : null;
  const ordered = [...stickies].sort((a, b) => a.z - b.z);
  const shownOf = (s: Sticky) => edit?.selectedId === s.id || (!!s.text.trim() && !s.hidden && !pinsOnly);
  const delay = (i: number) => (intro ? { animationDelay: `${i * INTRO_STEP}ms` } : undefined);
  const introOrder = new Map([...stickies].sort((a, b) => a.u - b.u).map((s, i) => [s.id, i]));

  return (
    <div
      ref={wrap}
      className={`board${edit ? " editable" : ""}${intro ? " intro" : ""}`}
      style={{ height: CHART.H * scale || undefined, aspectRatio: scale ? undefined : `${CHART.W} / ${CHART.H}` }}
      onPointerDown={onPointerDown}
      onPointerMove={onPointerMove}
      onPointerUp={onPointerUp}
      onPointerCancel={() => (drag.current = null)}
      onClick={onPick && !edit ? (e) => { if (!(e.target as HTMLElement).closest("[data-sticky]")) onPick(null); } : undefined}
      aria-label={label ?? "Gram"}
      role="group"
    >
      <svg viewBox={`0 0 ${CHART.W} ${CHART.H}`} className="board-svg" aria-hidden="true">
        <Axes startLabel={startLabel} />
        {curve && <CurvePath d={curvePath(curve, g)} color={color} drawKey={drawKey} introDelay={intro ? stickies.length * INTRO_STEP + 200 : undefined} />}
        {!curve && curveOn && stickies.length < 2 && (
          <text className="msg" x={(g.l + g.r) / 2} y={g.t + 24} textAnchor="middle">Add at least two Stickies to draw a curve</text>
        )}
        {!stickies.length && edit && (
          <text className="msg" x={(g.l + g.r) / 2} y={g.y(0) - 16} textAnchor="middle">Click anywhere to add your first Sticky</text>
        )}
        {ordered.map((s) => {
          if (!shownOf(s)) return null;
          const r = boxRect(s), end = connectorEnd(r);
          return end ? (
            <line key={s.id} className="connector intro-fade" style={delay(introOrder.get(s.id)!)} x1={r.px} y1={r.py} x2={end.x} y2={end.y} />
          ) : null;
        })}
      </svg>
      {scale > 0 &&
        ordered.map((s) => (
          <Note
            key={s.id}
            s={s}
            scale={scale}
            selected={edit?.selectedId === s.id}
            shown={shownOf(s)}
            edit={edit}
            style={{ ...(noteColors && stickyVars(noteColors[s.id])), ...delay(introOrder.get(s.id)!) }}
            picked={picked === s.id}
            onPick={!edit ? onPick : undefined}
          />
        ))}
      {scale > 0 &&
        stickies.map((s) => {
          const shown = shownOf(s);
          return (
            <div
              key={s.id}
              data-pin={s.id}
              className={`pin intro-fade${!shown && s.text.trim() ? " note-hidden" : ""}`}
              style={{ left: g.x(s.u) * scale, top: g.y(s.v) * scale, background: shown || !s.text.trim() ? color : undefined, ...delay(introOrder.get(s.id)!) }}
              title={s.text.trim() ? undefined : "Empty Sticky"}
            />
          );
        })}
    </div>
  );
}

function Axes({ startLabel }: { startLabel: string }) {
  const y0 = g.y(0);
  const label = startLabel.trim() || "Your start";
  return (
    <g>
      {Array.from({ length: 9 }, (_, i) => (
        <line key={i} className="grid" x1={g.x((i + 1) / 10)} y1={g.t} x2={g.x((i + 1) / 10)} y2={g.b} />
      ))}
      {[1, 0.5, -0.5, -1].map((v) => <line key={v} className="grid" x1={g.l} y1={g.y(v)} x2={g.r} y2={g.y(v)} />)}
      <line className="axis" x1={g.l} y1={g.t} x2={g.l} y2={g.b} />
      <line className="axis" x1={g.l} y1={y0} x2={g.r - 8} y2={y0} />
      <path className="axis-fill" d={`M${g.r} ${y0} l-11 -6 v12 z`} />
      {([[1, "🙂", "Happy"], [0, "😐", "Neutral"], [-1, "🙁", "Unhappy"]] as const).map(([v, e, name]) => (
        <text key={v} className="face" x={g.l - 30} y={g.y(v)} textAnchor="middle" dominantBaseline="central" role="img" aria-label={name}>
          {e}
        </text>
      ))}
      <text className="lab" x={g.l + 8} y={y0 + 20}>{label.length > 60 ? label.slice(0, 59) + "…" : label}</text>
      <text className="lab" x={g.r - 12} y={y0 + 20} textAnchor="end">Now</text>
    </g>
  );
}

function CurvePath({ d, color, drawKey, introDelay }: { d: string; color: string; drawKey?: number; introDelay?: number }) {
  const ref = useRef<SVGPathElement>(null);
  const lastKey = useRef(drawKey);
  useEffect(() => {
    const p = ref.current;
    if (!p || matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    const replay = introDelay !== undefined || (drawKey !== undefined && drawKey !== lastKey.current);
    lastKey.current = drawKey;
    if (!replay) return;
    const L = p.getTotalLength();
    p.style.strokeDasharray = `${L}`;
    const a = p.animate([{ strokeDashoffset: L }, { strokeDashoffset: 0 }], { duration: 1000, delay: introDelay ?? 0, easing: "ease-out", fill: "backwards" });
    a.onfinish = () => (p.style.strokeDasharray = "");
    return () => a.cancel();
  }, [drawKey, introDelay]);
  return (
    <>
      <path className="curve-halo" d={d} />
      <path ref={ref} className="curve" d={d} style={{ stroke: color }} />
    </>
  );
}

function Note({ s, scale, selected, shown, edit, style, picked, onPick }: {
  s: Sticky; scale: number; selected: boolean; shown: boolean; edit?: BoardEdit; style?: React.CSSProperties;
  picked?: boolean; onPick?: (id: string) => void;
}) {
  const r = boxRect(s);
  const textRef = useRef<HTMLTextAreaElement & HTMLDivElement>(null);
  const [over, setOver] = useState(false);

  useLayoutEffect(() => {
    if (textRef.current && shown) setOver(fitFont(textRef.current));
  }, [s.text, r.w, r.h, scale, selected, shown]);

  useEffect(() => {
    if (selected && textRef.current) {
      const ta = textRef.current as HTMLTextAreaElement;
      ta.focus({ preventScroll: true });
      ta.setSelectionRange?.(ta.value.length, ta.value.length);
    }
  }, [selected]);

  const toolsBelow = r.by < 40;
  const cls = ["note", "intro-pop", selected && "sel", picked && "picked", onPick && "pickable", !shown && "concealed", over && "over", toolsBelow && "tools-below"].filter(Boolean).join(" ");
  return (
    <div
      data-sticky={s.id}
      className={cls}
      style={{ left: r.bx * scale, top: r.by * scale, width: r.w * scale, height: r.h * scale, zIndex: s.z, ...style }}
      {...(onPick && shown && {
        role: "button",
        tabIndex: 0,
        "aria-pressed": !!picked,
        "aria-label": `Sticky: ${s.text.trim() || "(empty)"}`,
        onClick: () => onPick(s.id),
        onKeyDown: (e: React.KeyboardEvent) => {
          if (e.key === "Enter" || e.key === " ") { e.preventDefault(); onPick(s.id); }
        },
      })}
    >
      {selected && edit && (
        <>
          <div className="tools">
            <button type="button" onClick={() => edit.fitToText(s.id, scale)}>Fit text</button>
            {s.text.trim() && <button type="button" onClick={() => edit.hide(s.id)}>Hide</button>}
            <button type="button" onClick={() => edit.remove(s.id)}>Delete</button>
          </div>
          <div className="grip" data-role="box" title="Drag to move the note" />
          <textarea
            ref={textRef}
            className="note-text"
            value={s.text}
            maxLength={4000}
            placeholder="Type, or leave empty"
            aria-label="Sticky text"
            onChange={(e) => edit.update(s.id, { text: e.target.value })}
            onKeyDown={(e) => e.key === "Escape" && edit.select(null)}
          />
        </>
      )}
      {!selected && (
        <div ref={textRef} className="note-text">{s.text}</div>
      )}
      {edit && <div className="resize" data-role="resize" aria-hidden="true" />}
    </div>
  );
}
