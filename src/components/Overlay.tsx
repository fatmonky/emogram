"use client";

import Link from "next/link";
import { useMemo, useState, useTransition } from "react";
import { setStickyColor } from "@/app/r/actions";
import { ExportButton, type Exportable } from "@/components/ExportDialog";
import { StickyColorPicker } from "@/components/StickyColorPicker";
import { curvePath, makeCurve } from "@/lib/gram/curve";
import { CHART, chartGeom as g } from "@/lib/gram/geometry";
import { colorFor } from "@/lib/gram/palette";
import { BAND_NAME, CLOSENESS, GRID, computeRegions, pinsNear, type Closeness, type Region } from "@/lib/gram/regions";
import { DEFAULT_STICKY_COLOR, stickyVars, withStickyColor, type StickyColor, type StickyColorMap } from "@/lib/gram/stickyColors";
import type { Sticky } from "@/lib/gram/types";

export type OverlayGram = {
  gramId: string;
  userId: string;
  displayName: string;
  colorIndex: number;
  startLabel: string;
  stickies: Sticky[];
  curveOn: boolean;
  pinsOnly: boolean;
  stickyColors: StickyColorMap;
};

type Props = { projectId: string; projectName: string; primer: string; grams: OverlayGram[] };

const today = () => new Date().toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" });

export function Overlay({ projectId, projectName, primer, grams }: Props) {
  const people = useMemo(
    () =>
      grams.map((gr, i) => ({
        ...gr,
        color: colorFor(gr.colorIndex),
        anonName: `Interviewee ${i + 1}`,
        curve: makeCurve(gr.stickies),
      })),
    [grams],
  );
  const [on, setOn] = useState(() => new Set(people.map((p) => p.userId)));
  const [threshold, setThreshold] = useState(Math.min(4, Math.max(2, Math.ceil(people.length * 0.6))));
  const [closeness, setCloseness] = useState<Closeness>("close");
  const [anon, setAnon] = useState(false);
  // While an area is open its highlights are frozen, so switching people off only changes the list.
  const [open, setOpen] = useState<{ regions: Region[]; index: number } | null>(null);
  // Or a single Sticky, picked by clicking its pin. Works anywhere, highlighted or not.
  const [pick, setPick] = useState<{ userId: string; stickyId: string } | null>(null);
  // The Researcher's Sticky colours, per Gram. Changed here or on a Gram's own page.
  const [colors, setColors] = useState<Record<string, StickyColorMap>>(() =>
    Object.fromEntries(grams.map((gr) => [gr.gramId, gr.stickyColors])),
  );
  const [colorError, setColorError] = useState<string | null>(null);
  const [, startTransition] = useTransition();

  function recolour(gramId: string, stickyId: string, c: StickyColor) {
    const before = colors[gramId] ?? {};
    setColors((m) => ({ ...m, [gramId]: withStickyColor(m[gramId] ?? {}, stickyId, c) }));
    setColorError(null);
    startTransition(async () => {
      const res = await setStickyColor(projectId, gramId, stickyId, c);
      if ("error" in res) {
        setColors((m) => ({ ...m, [gramId]: before }));
        setColorError(res.error ?? "Couldn't save the colour.");
      }
    });
  }

  const visible = people.filter((p) => on.has(p.userId));
  const withCurves = visible.filter((p) => p.curve);
  const maxThr = Math.max(2, withCurves.length);
  const thr = Math.min(threshold, maxThr);
  const live = useMemo(() => {
    const curves = people.filter((p) => on.has(p.userId) && p.curve).map((p) => ({ id: p.userId, curve: p.curve! }));
    return curves.length >= 2 ? computeRegions(curves, { threshold: thr, closeness: CLOSENESS[closeness] }) : [];
  }, [people, on, thr, closeness]);
  const regions = open?.regions ?? live;
  const sel = open ? open.regions[open.index] : null;
  const name = (p: { anonName: string; displayName: string }) => (anon ? p.anonName : p.displayName);

  const cw = (g.r - g.l) / GRID.cols, ch = (g.b - g.t) / GRID.rows;

  function onChartClick(e: React.MouseEvent<SVGSVGElement>) {
    const rect = e.currentTarget.getBoundingClientRect();
    const x = ((e.clientX - rect.left) / rect.width) * CHART.W, y = ((e.clientY - rect.top) / rect.height) * CHART.H;
    const j = Math.floor((x - g.l) / cw), r = Math.floor((y - g.t) / ch);
    let best = -1, bestD = 2.5;
    regions.forEach((reg, i) => {
      for (const [a, b] of reg.cells) {
        const d = Math.hypot(a - j, ((b - r) * ch) / cw);
        if (d < bestD) { bestD = d; best = i; }
      }
    });
    setOpen(best >= 0 ? { regions, index: best } : null);
    setPick(null);
  }

  function pickSticky(userId: string, stickyId: string) {
    setOpen(null);
    setPick((cur) => (cur?.userId === userId && cur.stickyId === stickyId ? null : { userId, stickyId }));
  }

  const picked = (() => {
    if (!pick) return null;
    const person = people.find((p) => p.userId === pick.userId && on.has(p.userId));
    const sticky = person?.stickies.find((s) => s.id === pick.stickyId);
    return person && sticky ? { person, sticky } : null;
  })();

  const exportables: Exportable[] = [
    {
      key: "overlay",
      label: "Overlay with highlights",
      anonAllowed: true,
      fileBase: () => "overlay",
      build: (a) => ({
        kind: "overlay",
        title: `Overlay: ${withCurves.length} Gram${withCurves.length === 1 ? "" : "s"}`,
        subtitle: `${projectName} · Yellow: at least ${thr} people ${closeness} · Each Gram runs from that person's own start to now`,
        anon: a, exportedOn: today(),
        legend: withCurves.map((p) => ({ label: a ? p.anonName : p.displayName, color: p.color, start: p.startLabel || "—" })),
        curves: withCurves.map((p) => ({ color: p.color, pins: p.stickies })),
        regions, grid: GRID,
      }),
    },
    ...people.map<Exportable>((p) => ({
      key: p.userId,
      label: `${p.displayName}'s Gram`,
      anonAllowed: true,
      fileBase: (a) => `${a ? p.anonName : p.displayName} gram`,
      build: (a) => ({
        kind: "gram",
        title: `${a ? p.anonName : p.displayName}'s Gram`,
        subtitle: `${projectName} · Starts: "${p.startLabel || "—"}"`,
        anon: a, exportedOn: today(), primer, startLabel: p.startLabel,
        stickies: p.stickies, curveOn: p.curveOn, pinsOnly: p.pinsOnly, color: p.color, stickyColors: colors[p.gramId],
      }),
    })),
  ];

  if (!people.length)
    return <p className="muted">No completed Grams yet. A Gram appears here once its Interviewee presses &quot;I&apos;m done&quot;.</p>;

  return (
    <div className="stack">
      <div className="row">
        {people.map((p) => (
          <button
            key={p.userId}
            type="button"
            className="person"
            aria-pressed={on.has(p.userId)}
            style={{ "--c": p.color } as React.CSSProperties}
            onClick={() => setOn((s) => { const n = new Set(s); if (n.has(p.userId)) n.delete(p.userId); else n.add(p.userId); return n; })}
          >
            <span className="sw" />{name(p)}{!p.curve && <span className="small muted"> (too few Stickies)</span>}
          </button>
        ))}
      </div>
      <div className="row small">
        <label className="row" style={{ gap: 6 }}>Highlight where at least <strong>{thr}</strong> people
          <input type="range" min={2} max={maxThr} value={thr} onChange={(e) => { setThreshold(Number(e.target.value)); setOpen(null); }} />
        </label>
        <label className="row" style={{ gap: 6 }}>are
          <select className="input" style={{ width: "auto" }} value={closeness} onChange={(e) => { setCloseness(e.target.value as Closeness); setOpen(null); }}>
            {Object.keys(CLOSENESS).map((k) => <option key={k} value={k}>{k}</option>)}
          </select>
        </label>
        <span className="spacer" />
        <label className="check" style={{ alignItems: "center" }}><input type="checkbox" checked={anon} onChange={(e) => setAnon(e.target.checked)} /> Hide names</label>
        <ExportButton items={exportables} />
      </div>

      <div className="ov-grid">
        <div className="board ov-board">
          <svg viewBox={`0 0 ${CHART.W} ${CHART.H}`} className="board-svg" onClick={onChartClick} role="img" aria-label="Overlay of completed Grams">
            <OverlayAxes />
            {regions.map((reg, i) => reg.cells.map(([j, r]) => (
              <rect key={`${i}-${j}-${r}`} className="hot" x={g.l + j * cw} y={g.t + r * ch} width={cw + 0.4} height={ch + 0.4} />
            )))}
            {sel && <path className="sel-edge" d={outline(sel, cw, ch)} />}
            {visible.map((p) => (
              <g key={p.userId} opacity={(sel && !sel.ids.has(p.userId)) || (picked && picked.person.userId !== p.userId) ? 0.2 : 1}>
                {p.curve && <path d={curvePath(p.curve, g)} fill="none" stroke={p.color} strokeWidth={3} strokeLinecap="round" />}
                {p.stickies.map((s) => {
                  const isPicked = picked?.sticky.id === s.id && picked.person.userId === p.userId;
                  const label = `${name(p)}: ${s.text.trim() || "(empty Sticky)"}`;
                  return (
                    <g
                      key={s.id}
                      className="ov-pin"
                      role="button"
                      tabIndex={0}
                      aria-label={label}
                      aria-pressed={isPicked}
                      onClick={(e) => { e.stopPropagation(); pickSticky(p.userId, s.id); }}
                      onKeyDown={(e) => { if (e.key === "Enter" || e.key === " ") { e.preventDefault(); pickSticky(p.userId, s.id); } }}
                    >
                      <title>{label}</title>
                      <circle cx={g.x(s.u)} cy={g.y(s.v)} r={11} fill="transparent" />
                      {isPicked && <circle className="ov-pin-ring" cx={g.x(s.u)} cy={g.y(s.v)} r={10} stroke={p.color} />}
                      <circle cx={g.x(s.u)} cy={g.y(s.v)} r={isPicked ? 6.5 : 4.5} fill={p.color} />
                    </g>
                  );
                })}
              </g>
            ))}
          </svg>
        </div>

        <aside className="card ov-panel" aria-live="polite">
          {picked ? (
            <StickyDetail
              person={picked.person}
              sticky={picked.sticky}
              color={colors[picked.person.gramId]?.[picked.sticky.id] ?? DEFAULT_STICKY_COLOR}
              onColor={(c) => recolour(picked.person.gramId, picked.sticky.id, c)}
              error={colorError}
              name={name}
              projectId={projectId}
              onClose={() => setPick(null)}
            />
          ) : !sel ? (
            <>
              <h3>{regions.length ? `${regions.length} highlighted area${regions.length > 1 ? "s" : ""}` : "No highlighted areas"}</h3>
              <p className="small muted">
                {regions.length
                  ? "Click a yellow area to see who is there and what their Stickies said, or click any dot to read that one Sticky."
                  : withCurves.length < 2
                    ? "Highlights appear once at least two people with a curve are switched on. Click any dot to read its Sticky."
                    : `No spot has ${thr} or more curves close together. Lower the number or choose "roughly together". Click any dot to read its Sticky.`}
              </p>
            </>
          ) : (
            <RegionDetail
              reg={sel}
              people={people}
              colors={colors}
              on={on}
              name={name}
              projectId={projectId}
              onClose={() => setOpen(null)}
            />
          )}
        </aside>
      </div>
    </div>
  );
}

function StickyDetail({ person, sticky, color, onColor, error, name, projectId, onClose }: {
  person: OverlayGram & { color: string; anonName: string };
  sticky: Sticky;
  color: StickyColor;
  onColor: (c: StickyColor) => void;
  error: string | null;
  name: (p: { anonName: string; displayName: string }) => string;
  projectId: string;
  onClose: () => void;
}) {
  const where = sticky.v > 0.25 ? "a high point" : sticky.v < -0.25 ? "a low point" : "around neutral";
  return (
    <>
      <div className="row" style={{ gap: 8 }}>
        <span className="swatch" style={{ "--c": person.color } as React.CSSProperties} />
        <h3 style={{ margin: 0 }}>{name(person)}</h3>
        <span className="spacer" />
        <button type="button" className="btn quiet small" onClick={onClose}>Close</button>
      </div>
      <p className="small muted">
        Starts &quot;{person.startLabel || "—"}&quot;. This Sticky is {where}, about {Math.round(sticky.u * 100)}% of the way from their start to now.
      </p>
      <p className="said" style={stickyVars(color)}>{sticky.text.trim() || <em>(empty Sticky, pin only)</em>} <span className="mono small">{sticky.v >= 0 ? "+" : ""}{sticky.v.toFixed(2)}</span></p>
      <div className="row small" style={{ gap: 8 }}>Colour <StickyColorPicker value={color} onChange={onColor} /></div>
      {error && <p className="error small" role="alert">{error}</p>}
      {sticky.hidden && <p className="small muted">They hid this note on their Gram.</p>}
      <Link className="small" href={`/r/p/${projectId}/gram/${person.gramId}`}>Open {name(person)}&apos;s Gram</Link>
    </>
  );
}

function RegionDetail({ reg, people, colors, on, name, projectId, onClose }: {
  reg: Region;
  people: (OverlayGram & { color: string; anonName: string })[];
  colors: Record<string, StickyColorMap>;
  on: Set<string>;
  name: (p: { anonName: string; displayName: string }) => string;
  projectId: string;
  onClose: () => void;
}) {
  const inArea = people.filter((p) => reg.ids.has(p.userId));
  const shown = inArea.filter((p) => on.has(p.userId)), off = inArea.filter((p) => !on.has(p.userId));
  const total = people.filter((p) => on.has(p.userId)).length;
  return (
    <>
      <h3>{BAND_NAME[reg.band]}: {shown.length} of {total} people</h3>
      <p className="small muted">
        About {Math.round(reg.u0 * 100)}–{Math.round(reg.u1 * 100)}% of the way from each person&apos;s start to now.{" "}
        <button type="button" className="btn quiet small" onClick={onClose}>Close</button>
      </p>
      {shown.map((p) => {
        const said = pinsNear(reg, p.stickies);
        return (
          <div key={p.userId} className="who">
            <div className="row" style={{ gap: 8 }}>
              <span className="swatch" style={{ "--c": p.color } as React.CSSProperties} />
              <strong>{name(p)}</strong>
              <span className="small muted">starts &quot;{p.startLabel || "—"}&quot;</span>
              <Link className="small" href={`/r/p/${projectId}/gram/${p.gramId}`}>Open Gram</Link>
            </div>
            {said.length ? said.map((s) => (
              <p key={s.id} className="said" style={stickyVars(colors[p.gramId]?.[s.id])}>{s.text.trim() || <em>(empty Sticky, pin only)</em>} <span className="mono small">{s.v >= 0 ? "+" : ""}{s.v.toFixed(2)}</span></p>
            )) : <p className="small muted"><em>No Sticky here. Only their curve passes through.</em></p>}
          </div>
        );
      })}
      {off.length > 0 && <p className="small muted">Switched off: {off.map((p) => name(p)).join(", ")}</p>}
    </>
  );
}

function OverlayAxes() {
  const y0 = g.y(0);
  return (
    <g>
      {Array.from({ length: 9 }, (_, i) => <line key={i} className="grid" x1={g.x((i + 1) / 10)} y1={g.t} x2={g.x((i + 1) / 10)} y2={g.b} />)}
      {[1, 0.5, -0.5, -1].map((v) => <line key={v} className="grid" x1={g.l} y1={g.y(v)} x2={g.r} y2={g.y(v)} />)}
      <line className="axis" x1={g.l} y1={g.t} x2={g.l} y2={g.b} />
      <line className="axis" x1={g.l} y1={y0} x2={g.r - 8} y2={y0} />
      <path className="axis-fill" d={`M${g.r} ${y0} l-11 -6 v12 z`} />
      {([[1, "🙂", "Happy"], [0, "😐", "Neutral"], [-1, "🙁", "Unhappy"]] as const).map(([v, e, n]) => (
        <text key={v} className="face" x={g.l - 30} y={g.y(v)} textAnchor="middle" dominantBaseline="central" aria-label={n}>{e}</text>
      ))}
      <text className="lab" x={g.l + 8} y={y0 + 20}>Each person&apos;s own start</text>
      <text className="lab" x={g.r - 12} y={y0 + 20} textAnchor="end">Now</text>
    </g>
  );
}

function outline(reg: Region, cw: number, ch: number) {
  const key = new Set(reg.cells.map(([a, b]) => `${a},${b}`));
  const has = (a: number, b: number) => key.has(`${a},${b}`);
  let d = "";
  for (const [j, r] of reg.cells) {
    const x = g.l + j * cw, y = g.t + r * ch;
    if (!has(j, r - 1)) d += `M${x} ${y}h${cw}`;
    if (!has(j, r + 1)) d += `M${x} ${y + ch}h${cw}`;
    if (!has(j - 1, r)) d += `M${x} ${y}v${ch}`;
    if (!has(j + 1, r)) d += `M${x + cw} ${y}v${ch}`;
  }
  return d;
}
