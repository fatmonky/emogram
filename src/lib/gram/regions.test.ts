import { describe, expect, it } from "vitest";
import { makeCurve } from "./curve";
import { band, computeRegions, pinsNear } from "./regions";

const curve = (pins: [number, number][]) => makeCurve(pins.map(([u, v]) => ({ u, v })))!;

describe("computeRegions", () => {
  // Four people with the same dip-then-peak shape, one person who stays high.
  const shared: [number, number][] = [[0, 0.6], [0.2, -0.6], [0.5, 0.6], [1, 0]];
  const curves = [
    { id: "a", curve: curve(shared) },
    { id: "b", curve: curve(shared.map(([u, v]) => [u, v - 0.05])) },
    { id: "c", curve: curve(shared.map(([u, v]) => [u, v + 0.05])) },
    { id: "d", curve: curve(shared.map(([u, v]) => [u, v * 0.95])) },
    { id: "m", curve: curve([[0, 0.8], [1, 0.9]]) },
  ];

  it("finds the shared trough and names it a low point", () => {
    const regions = computeRegions(curves, { threshold: 4, closeness: 0.15 });
    const low = regions.filter((r) => r.band === -1);
    expect(low.length).toBeGreaterThan(0);
    const trough = low.find((r) => r.u0 <= 0.2 && r.u1 >= 0.2)!;
    expect([...trough.ids].sort()).toEqual(["a", "b", "c", "d"]);
  });

  it("never joins cells from different bands into one area", () => {
    const regions = computeRegions(curves, { threshold: 4, closeness: 0.15 });
    const rows = 24;
    for (const r of regions) {
      const bands = new Set(r.cells.map(([, row]) => band(1 - ((row + 0.5) * 2) / rows)));
      expect(bands.size).toBe(1);
    }
  });

  it("highlights nothing when too few curves agree", () => {
    expect(computeRegions(curves, { threshold: 6, closeness: 0.15 })).toEqual([]);
  });

  it("pinsNear keeps notes close to the area in time and height", () => {
    const [trough] = computeRegions(curves, { threshold: 4, closeness: 0.15 }).filter((r) => r.band === -1);
    const near = pinsNear(trough, [{ u: 0.2, v: -0.6 }, { u: 0.2, v: 0.8 }, { u: 0.9, v: -0.6 }]);
    expect(near).toEqual([{ u: 0.2, v: -0.6 }]);
  });
});
