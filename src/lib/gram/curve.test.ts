import { describe, expect, it } from "vitest";
import { makeCurve } from "./curve";

describe("makeCurve", () => {
  it("needs at least two pins", () => {
    expect(makeCurve([])).toBeNull();
    expect(makeCurve([{ u: 0.5, v: 0 }])).toBeNull();
  });

  it("passes through every pin, whatever order they were added in", () => {
    const pins = [{ u: 0.8, v: -0.6 }, { u: 0.1, v: 0.7 }, { u: 0.45, v: 0.2 }];
    const c = makeCurve(pins)!;
    for (const p of pins) expect(c.f(p.u)).toBeCloseTo(p.v, 6);
    expect(c.u0).toBe(0.1);
    expect(c.u1).toBe(0.8);
  });

  it("never overshoots past the smiley or the unhappy face", () => {
    const c = makeCurve([{ u: 0, v: -1 }, { u: 0.1, v: 1 }, { u: 0.2, v: -1 }, { u: 0.9, v: 1 }, { u: 1, v: 1 }])!;
    for (let u = 0; u <= 1; u += 0.001) {
      expect(c.f(u)).toBeLessThanOrEqual(1 + 1e-9);
      expect(c.f(u)).toBeGreaterThanOrEqual(-1 - 1e-9);
    }
  });

  it("copes with two pins at the same moment", () => {
    const c = makeCurve([{ u: 0.5, v: 0.5 }, { u: 0.5, v: -0.5 }])!;
    expect(Number.isFinite(c.f(0.5))).toBe(true);
  });
});
