import { curvePath, makeCurve } from "@/lib/gram/curve";
import { boxRect, chartGeom, clamp, connectorEnd, type Geom } from "@/lib/gram/geometry";
import type { Region } from "@/lib/gram/regions";
import { stickyPalette, type StickyColorMap } from "@/lib/gram/stickyColors";
import type { Pin, Sticky } from "@/lib/gram/types";
import { clip, esc, fitText, wrap, type Measure } from "./text";

/**
 * Builds a standalone SVG of a Gram or the Overlay at a fixed size, so an export looks the
 * same whatever screen it was made on. PNG, JPG and PDF are drawn from this SVG.
 * Exports always use a light palette and a system font.
 */
export const EXPORT_SIZE = { W: 1400, H: 900 } as const;
const { W, H } = EXPORT_SIZE;
const M = 48;
const PAL = {
  bg: "#f4f6f9", chart: "#ffffff", fg: "#1b2030", muted: "#5b6377", line: "#d6dbe5", grid: "#e7ebf2",
  ink: "#2346a8", hl: "#ffc400",
};
export const EXPORT_FONT = "'Helvetica Neue', Helvetica, Arial, sans-serif";
const EMOJI_FONT = "'Apple Color Emoji', 'Segoe UI Emoji', 'Noto Color Emoji', sans-serif";

type Common = { title: string; subtitle: string; anon: boolean; exportedOn: string };
export type GramExport = Common & {
  kind: "gram";
  primer: string;
  startLabel: string;
  stickies: readonly Sticky[];
  curveOn: boolean;
  pinsOnly: boolean;
  color: string;
  /** The Researcher's colour per Sticky; Stickies not listed are yellow. */
  stickyColors?: StickyColorMap;
};
export type OverlayExport = Common & {
  kind: "overlay";
  legend: readonly { label: string; color: string; start: string }[];
  curves: readonly { color: string; pins: readonly Pin[] }[];
  regions: readonly Region[];
  grid: { cols: number; rows: number };
};
export type ExportInput = GramExport | OverlayExport;

export function buildExportSvg(input: ExportInput, measure: Measure): string {
  const T = (x: number, y: number, size: number, fill: string, text: string, extra = "") =>
    `<text x="${x}" y="${y}" font-family="${EXPORT_FONT}" font-size="${size}" fill="${fill}" ${extra}>${esc(text)}</text>`;
  const one = (text: string, size: number, maxW: number, weight = 400) =>
    clip(wrap(text, size, maxW, measure, weight), 1, size, maxW, measure, weight)[0] ?? "";
  const tspans = (lines: string[], x: number, y0: number, lh: number) =>
    lines.map((l, i) => `<tspan x="${x}" y="${(y0 + i * lh).toFixed(1)}">${esc(l)}</tspan>`).join("");

  type PanelGeom = Geom & { top: number; bottom: number };
  const chartGeomAt = (top: number, bottom: number): PanelGeom => {
    const l = M + 64, r = W - M - 22, t = top + 22, b = bottom - 22;
    return {
      W, H, l, r, t, b, top, bottom,
      x: (u) => l + u * (r - l),
      y: (v) => t + ((1 - v) / 2) * (b - t),
      u: (x) => (x - l) / (r - l),
      v: (y) => 1 - (2 * (y - t)) / (b - t),
    };
  };

  const axes = (g: PanelGeom, startLabel: string) => {
    let s = `<rect x="${M}" y="${g.top}" width="${W - 2 * M}" height="${g.bottom - g.top}" rx="10" fill="${PAL.chart}" stroke="${PAL.line}"/>`;
    for (let i = 1; i < 10; i++) s += `<line x1="${g.x(i / 10)}" y1="${g.t}" x2="${g.x(i / 10)}" y2="${g.b}" stroke="${PAL.grid}"/>`;
    for (const v of [1, 0.5, -0.5, -1]) s += `<line x1="${g.l}" y1="${g.y(v)}" x2="${g.r}" y2="${g.y(v)}" stroke="${PAL.grid}"/>`;
    const y0 = g.y(0);
    s += `<line x1="${g.l}" y1="${g.t}" x2="${g.l}" y2="${g.b}" stroke="${PAL.muted}" stroke-width="1.5"/>`;
    s += `<line x1="${g.l}" y1="${y0}" x2="${g.r - 8}" y2="${y0}" stroke="${PAL.muted}" stroke-width="1.5"/><path d="M${g.r} ${y0} l-11 -6 v12 z" fill="${PAL.muted}"/>`;
    for (const [v, e] of [[1, "🙂"], [0, "😐"], [-1, "🙁"]] as const)
      s += `<text x="${M + 32}" y="${g.y(v) + 11}" font-size="30" text-anchor="middle" font-family="${EMOJI_FONT}">${e}</text>`;
    s += T(g.l + 8, y0 + 21, 14, PAL.muted, one(startLabel || "Start", 14, 420));
    s += T(g.r - 10, y0 + 21, 14, PAL.muted, "Now", 'text-anchor="end"');
    return s;
  };

  let body = T(M, M + 26, 30, PAL.fg, one(input.title, 30, W - 2 * M, 700), 'font-weight="700"');
  body += T(M, M + 52, 15, PAL.muted, one(input.subtitle, 15, W - 2 * M));
  const chartBottom = H - 46;

  if (input.kind === "overlay") {
    const colW = (W - 2 * M) / 3, ly = M + 84;
    input.legend.forEach((p, i) => {
      const x = M + (i % 3) * colW, y = ly + Math.floor(i / 3) * 26;
      body += `<circle cx="${x + 7}" cy="${y - 5}" r="7" fill="${p.color}"/>`;
      body += T(x + 22, y, 15, PAL.fg, one(`${p.label} · starts "${p.start}"`, 15, colW - 36));
    });
    const g = chartGeomAt(ly + Math.ceil(input.legend.length / 3) * 26 + 2, chartBottom);
    body += axes(g, "Each person's own start");
    const cw = (g.r - g.l) / input.grid.cols, ch = (g.b - g.t) / input.grid.rows;
    for (const reg of input.regions)
      for (const [j, r] of reg.cells)
        body += `<rect x="${(g.l + j * cw).toFixed(1)}" y="${(g.t + r * ch).toFixed(1)}" width="${(cw + 0.5).toFixed(1)}" height="${(ch + 0.5).toFixed(1)}" fill="${PAL.hl}" fill-opacity="0.38"/>`;
    for (const c of input.curves) {
      const curve = makeCurve(c.pins);
      if (curve) body += `<path d="${curvePath(curve, g, 220)}" fill="none" stroke="${c.color}" stroke-width="3" stroke-linecap="round"/>`;
      for (const p of c.pins) body += `<circle cx="${g.x(p.u)}" cy="${g.y(p.v)}" r="4.5" fill="${c.color}"/>`;
    }
  } else {
    // Primer box
    const pw = W - 2 * M - 32, py = M + 70;
    const pl = clip(wrap(input.primer, 16, pw, measure), 3, 16, pw, measure);
    const ph = 30 + pl.length * 22;
    body += `<rect x="${M}" y="${py}" width="${W - 2 * M}" height="${ph}" rx="8" fill="${PAL.chart}" stroke="${PAL.line}"/><rect x="${M}" y="${py}" width="5" height="${ph}" fill="${PAL.ink}"/>`;
    body += T(M + 18, py + 20, 11, PAL.muted, "PRIMER", 'letter-spacing="1.2"');
    body += `<text font-family="${EXPORT_FONT}" font-size="16" fill="${PAL.fg}">${tspans(pl, M + 18, py + 42, 22)}</text>`;

    const g = chartGeomAt(py + ph + 14, chartBottom);
    body += axes(g, input.startLabel);
    if (input.curveOn) {
      const curve = makeCurve(input.stickies);
      if (curve) body += `<path d="${curvePath(curve, g, 220)}" fill="none" stroke="${input.color}" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/>`;
    }
    // Scale note sizes from the editor's chart units into the export's chart area.
    const k = clamp(Math.min((g.r - g.l) / (chartGeom.r - chartGeom.l), (g.b - g.t) / (chartGeom.b - chartGeom.t)), 0.6, 1.8);
    const boxes = [...input.stickies]
      .sort((a, b) => a.z - b.z)
      .map((s) => {
        const r = boxRect({ ...s, w: s.w * k, h: s.h * k, ox: s.ox * k, oy: s.oy * k }, g);
        // keep notes inside the chart panel
        const by = clamp(r.by, g.top + 6, g.bottom - 6 - r.h), bx = clamp(r.bx, M + 6, W - M - 6 - r.w);
        return { s, r: { ...r, bx, by }, shown: !!s.text.trim() && !s.hidden && !input.pinsOnly };
      });
    for (const { r, shown } of boxes) {
      const end = shown ? connectorEnd(r) : null;
      if (end) body += `<line x1="${r.px}" y1="${r.py}" x2="${end.x}" y2="${end.y}" stroke="${PAL.muted}" stroke-width="1.5" stroke-dasharray="5 4"/>`;
    }
    for (const { s, r, shown } of boxes) {
      if (!shown) continue;
      const paper = stickyPalette(input.stickyColors?.[s.id]);
      const fit = fitText(s.text, r, measure);
      body += `<rect x="${r.bx + 3}" y="${r.by + 4}" width="${r.w}" height="${r.h}" fill="${paper.edge}"/>`;
      body += `<rect x="${r.bx}" y="${r.by}" width="${r.w}" height="${r.h}" fill="${paper.paper}" stroke="${paper.edge}"/>`;
      body += `<text font-family="${EXPORT_FONT}" font-size="${fit.size}" font-weight="500" fill="${paper.ink}">${tspans(fit.lines, r.bx + 9, r.by + 9 + fit.size * 0.92, fit.lineHeight)}</text>`;
    }
    for (const { r } of boxes) body += `<circle cx="${r.px}" cy="${r.py}" r="7" fill="${input.color}" stroke="#ffffff" stroke-width="3"/>`;
  }

  body += T(M, H - 20, 13, PAL.muted, `Emogram · exported ${input.exportedOn}`);
  if (input.anon) body += T(W - M, H - 20, 13, PAL.muted, "Names removed", 'text-anchor="end"');
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${W}" height="${H}" viewBox="0 0 ${W} ${H}"><rect width="${W}" height="${H}" fill="${PAL.bg}"/>${body}</svg>`;
}

/** File name like emogram-overlay-names-removed-2026-11-28.png */
export function exportFileName(base: string, anon: boolean, ext: string, date = new Date()) {
  const d = `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
  const slug = base.toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "") || "gram";
  return `emogram-${slug}${anon ? "-names-removed" : ""}-${d}.${ext}`;
}
