/**
 * Chart coordinates. Every Gram is the same width (decision from the Overlay grilling), so
 * the editor works in fixed chart units and scales them to the screen. Sticky sizes and
 * offsets are stored in these units, which keeps a Gram looking the same on any laptop.
 */
export const CHART = { W: 1200, H: 680 } as const;

export type Geom = {
  W: number;
  H: number;
  l: number;
  r: number;
  t: number;
  b: number;
  x: (u: number) => number;
  y: (v: number) => number;
  u: (x: number) => number;
  v: (y: number) => number;
};

export function makeGeom(W: number, H: number, pad = { l: 64, r: 18, t: 18, b: 18 }): Geom {
  const l = pad.l, r = W - pad.r, t = pad.t, b = H - pad.b;
  return {
    W, H, l, r, t, b,
    x: (u) => l + u * (r - l),
    y: (v) => t + ((1 - v) / 2) * (b - t),
    u: (x) => (x - l) / (r - l),
    v: (y) => 1 - (2 * (y - t)) / (b - t),
  };
}

export const chartGeom = makeGeom(CHART.W, CHART.H);

export const clamp = (x: number, a: number, b: number) => Math.max(a, Math.min(b, x));

export const DEFAULT_STICKY = { w: 150, h: 88 } as const;
const GAP = 12;

/** Where a new note sits next to its pin, flipped away from the chart's edges. */
export function defaultOffset(u: number, v: number, w: number, h: number) {
  return { ox: u > 0.68 ? -w - GAP : GAP, oy: v > 0.45 ? GAP : -h - GAP };
}

export type BoxRect = { px: number; py: number; bx: number; by: number; w: number; h: number };

/** The note's box in chart units, kept inside the chart. */
export function boxRect(
  s: { u: number; v: number; w: number; h: number; ox: number; oy: number },
  g: Geom = chartGeom,
): BoxRect {
  const w = Math.min(s.w, g.W - 4), h = Math.min(s.h, g.H - 4);
  const px = g.x(s.u), py = g.y(s.v);
  return { px, py, w, h, bx: clamp(px + s.ox, 2, g.W - w - 2), by: clamp(py + s.oy, 2, g.H - h - 2) };
}

/** The end of the line from the pin to the nearest edge of its note, or null if they touch. */
export function connectorEnd(r: BoxRect): { x: number; y: number } | null {
  const x = clamp(r.px, r.bx, r.bx + r.w), y = clamp(r.py, r.by, r.by + r.h);
  return Math.hypot(x - r.px, y - r.py) < 6 ? null : { x, y };
}
