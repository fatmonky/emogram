import type { Curve } from "./curve";

/** High (above +0.25), neutral, or low (below -0.25). A highlighted area never crosses bands. */
export type Band = 1 | 0 | -1;
export const band = (v: number): Band => (v > 0.25 ? 1 : v < -0.25 ? -1 : 0);
export const BAND_NAME: Record<Band, string> = { 1: "A high point", 0: "Around neutral", [-1]: "A low point" };

export type Region = {
  cells: [number, number][];
  /** Ids of everyone whose curve passes through the area. */
  ids: Set<string>;
  band: Band;
  u0: number;
  u1: number;
  vLo: number;
  vHi: number;
};

export type RegionOptions = {
  /** At least this many curves... */
  threshold: number;
  /** ...within this distance of a cell's centre, on the -1..1 scale. */
  closeness: number;
  cols?: number;
  rows?: number;
};

export const GRID = { cols: 48, rows: 24 } as const;
export const CLOSENESS = { "very close": 0.09, close: 0.15, "roughly together": 0.25 } as const;
export type Closeness = keyof typeof CLOSENESS;

/**
 * Splits the chart into a grid. A cell is "hot" when at least `threshold` curves pass within
 * `closeness` of its centre. Neighbouring hot cells in the same band join into one area.
 */
export function computeRegions(curves: readonly { id: string; curve: Curve }[], opts: RegionOptions): Region[] {
  const cols = opts.cols ?? GRID.cols, rows = opts.rows ?? GRID.rows;
  const { threshold, closeness } = opts;
  const vc = (r: number) => 1 - ((r + 0.5) * 2) / rows;
  const cells: Set<string>[][] = Array.from({ length: cols }, () => Array.from({ length: rows }, () => new Set<string>()));
  for (const { id, curve } of curves) {
    for (let j = 0; j < cols; j++) {
      const a = Math.max(j / cols, curve.u0), b = Math.min((j + 1) / cols, curve.u1);
      if (a > b) continue;
      const ys = [curve.f(a), curve.f((a + b) / 2), curve.f(b)];
      const lo = Math.min(...ys) - closeness, hi = Math.max(...ys) + closeness;
      for (let r = 0; r < rows; r++) if (vc(r) >= lo && vc(r) <= hi) cells[j][r].add(id);
    }
  }
  const hot = (j: number, r: number) => j >= 0 && j < cols && r >= 0 && r < rows && cells[j][r].size >= threshold;
  const seen = new Set<number>();
  const regions: Region[] = [];
  for (let j = 0; j < cols; j++)
    for (let r = 0; r < rows; r++) {
      const k = j * rows + r;
      if (!hot(j, r) || seen.has(k)) continue;
      const bd = band(vc(r));
      const reg: Region = { cells: [], ids: new Set(), band: bd, u0: 0, u1: 0, vLo: 0, vHi: 0 };
      const queue: [number, number][] = [[j, r]];
      seen.add(k);
      while (queue.length) {
        const [cj, cr] = queue.pop()!;
        reg.cells.push([cj, cr]);
        cells[cj][cr].forEach((id) => reg.ids.add(id));
        for (const [nj, nr] of [[cj + 1, cr], [cj - 1, cr], [cj, cr + 1], [cj, cr - 1]] as const) {
          const nk = nj * rows + nr;
          if (hot(nj, nr) && !seen.has(nk) && band(vc(nr)) === bd) {
            seen.add(nk);
            queue.push([nj, nr]);
          }
        }
      }
      const js = reg.cells.map((c) => c[0]), vs = reg.cells.map((c) => vc(c[1]));
      reg.u0 = Math.min(...js) / cols;
      reg.u1 = (Math.max(...js) + 1) / cols;
      reg.vLo = Math.min(...vs) - 1 / rows;
      reg.vHi = Math.max(...vs) + 1 / rows;
      regions.push(reg);
    }
  return regions;
}

/** The notes worth showing for an area: near it in time and in height. */
export function pinsNear<P extends { u: number; v: number }>(reg: Region, pins: readonly P[]): P[] {
  return pins.filter((p) => p.u >= reg.u0 - 0.05 && p.u <= reg.u1 + 0.05 && p.v >= reg.vLo - 0.2 && p.v <= reg.vHi + 0.2);
}
