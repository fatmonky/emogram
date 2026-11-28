import type { Geom } from "./geometry";
import { clamp } from "./geometry";
import type { Pin } from "./types";

export type Curve = { u0: number; u1: number; f: (u: number) => number };

/**
 * Monotone cubic (Fritsch–Carlson) through the pins, sorted by time. It never overshoots a
 * pin, so the curve always stays between the unhappy and smiley faces. Returns null for
 * fewer than two pins.
 */
export function makeCurve(points: readonly Pin[]): Curve | null {
  const pts = points.map((p) => ({ u: p.u, v: p.v })).sort((a, b) => a.u - b.u);
  for (let i = 1; i < pts.length; i++) if (pts[i].u <= pts[i - 1].u) pts[i].u = pts[i - 1].u + 1e-4;
  const n = pts.length;
  if (n < 2) return null;
  const xs = pts.map((p) => p.u), ys = pts.map((p) => p.v);
  const dx: number[] = [], m: number[] = [], t: number[] = new Array(n);
  for (let i = 0; i < n - 1; i++) {
    dx[i] = xs[i + 1] - xs[i];
    m[i] = (ys[i + 1] - ys[i]) / dx[i];
  }
  t[0] = m[0];
  t[n - 1] = m[n - 2];
  for (let i = 1; i < n - 1; i++) t[i] = m[i - 1] * m[i] <= 0 ? 0 : (m[i - 1] + m[i]) / 2;
  for (let i = 0; i < n - 1; i++) {
    if (m[i] === 0) {
      t[i] = 0;
      t[i + 1] = 0;
      continue;
    }
    const a = t[i] / m[i], b = t[i + 1] / m[i], s = a * a + b * b;
    if (s > 9) {
      const k = 3 / Math.sqrt(s);
      t[i] = k * a * m[i];
      t[i + 1] = k * b * m[i];
    }
  }
  const f = (uIn: number) => {
    const u = clamp(uIn, xs[0], xs[n - 1]);
    let i = 0;
    while (i < n - 2 && u > xs[i + 1]) i++;
    const h = dx[i], s = (u - xs[i]) / h, s2 = s * s, s3 = s2 * s;
    return (
      (2 * s3 - 3 * s2 + 1) * ys[i] +
      (s3 - 2 * s2 + s) * h * t[i] +
      (-2 * s3 + 3 * s2) * ys[i + 1] +
      (s3 - s2) * h * t[i + 1]
    );
  };
  return { u0: xs[0], u1: xs[n - 1], f };
}

/** SVG path data for a curve drawn in the given geometry. */
export function curvePath(c: Curve, g: Geom, samples = 180): string {
  let d = "";
  for (let k = 0; k <= samples; k++) {
    const u = c.u0 + ((c.u1 - c.u0) * k) / samples;
    d += (k ? "L" : "M") + g.x(u).toFixed(1) + " " + g.y(c.f(u)).toFixed(1);
  }
  return d;
}
