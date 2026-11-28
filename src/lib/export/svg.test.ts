import { describe, expect, it } from "vitest";
import { buildExportSvg, exportFileName } from "./svg";
import { fitText, wrap } from "./text";

// Every character is 0.6 × the font size wide.
const measure = (t: string, size: number) => t.length * size * 0.6;

const sticky = (over: Record<string, unknown> = {}) => ({
  id: "s1", u: 0.3, v: 0.5, text: "Got the offer", w: 150, h: 88, ox: 12, oy: -100, hidden: false, z: 1, ...over,
});

const gram = (over = {}) => ({
  kind: "gram" as const, title: "My Gram", subtitle: "Project", anon: false, exportedOn: "28 Nov 2026",
  primer: "Think about it", startLabel: "When I joined", stickies: [sticky()], curveOn: false, pinsOnly: false, color: "#2346a8",
  ...over,
});

describe("wrap and fitText", () => {
  it("wraps words to the width and splits words that are too long", () => {
    // At size 10 each character is 6px wide.
    expect(wrap("aa bb cc", 10, 30, measure)).toEqual(["aa bb", "cc"]);
    expect(wrap("aa bb cc", 10, 24, measure)).toEqual(["aa", "bb", "cc"]);
    expect(wrap("abcdefghij", 10, 30, measure)).toEqual(["abcde", "fghij"]);
    expect(wrap("one\ntwo", 10, 300, measure)).toEqual(["one", "two"]);
  });

  it("shrinks the font until the text fits, then clips with an ellipsis", () => {
    const short = fitText("Hi", { w: 150, h: 88 }, measure);
    expect(short.size).toBe(22);
    const long = fitText("word ".repeat(400), { w: 150, h: 88 }, measure);
    expect(long.size).toBe(10);
    expect(long.clipped).toBe(true);
    expect(long.lines.at(-1)!.endsWith("…")).toBe(true);
  });
});

describe("buildExportSvg", () => {
  it("draws each Sticky in the Researcher's colour for it, yellow otherwise", () => {
    const two = [sticky(), sticky({ id: "s2", u: 0.7, text: "Reorg" })];
    const plain = buildExportSvg(gram({ stickies: two }), measure);
    expect(plain).toContain('fill="#ffe98a"');
    expect(plain).not.toContain('fill="#c7e3ff"');
    const coloured = buildExportSvg(gram({ stickies: two, stickyColors: { s2: "blue" } }), measure);
    expect(coloured).toContain('fill="#ffe98a"');
    expect(coloured).toContain('fill="#c7e3ff"');
  });

  it("escapes what people typed", () => {
    const svg = buildExportSvg(gram({ stickies: [sticky({ text: "<script>alert(1)</script> & co" })] }), measure);
    expect(svg).not.toContain("<script>");
    expect(svg).toContain("&lt;script&gt;");
    expect(svg).toContain("&amp; co");
  });

  it("leaves hidden notes and pins-only notes out, but keeps the pins", () => {
    const hidden = buildExportSvg(gram({ stickies: [sticky({ hidden: true })] }), measure);
    expect(hidden).not.toContain("Got the offer");
    expect(hidden).toContain("<circle");
    const pinsOnly = buildExportSvg(gram({ pinsOnly: true }), measure);
    expect(pinsOnly).not.toContain("Got the offer");
  });

  it("draws the curve only once it's been drawn", () => {
    const two = [sticky(), sticky({ id: "s2", u: 0.7, v: -0.4 })];
    const off = buildExportSvg(gram({ stickies: two }), measure);
    const on = buildExportSvg(gram({ stickies: two, curveOn: true }), measure);
    expect((on.match(/<path/g) ?? []).length).toBe((off.match(/<path/g) ?? []).length + 1);
  });

  it("marks the name-free version", () => {
    expect(buildExportSvg(gram({ anon: true }), measure)).toContain("Names removed");
    expect(buildExportSvg(gram(), measure)).not.toContain("Names removed");
  });

  it("draws the Overlay legend, curves and highlights", () => {
    const svg = buildExportSvg(
      {
        kind: "overlay", title: "Overlay", subtitle: "x", anon: true, exportedOn: "today",
        legend: [{ label: "Interviewee 1", color: "#111111", start: "Jan" }],
        curves: [{ color: "#111111", pins: [{ u: 0, v: 0 }, { u: 1, v: 1 }] }],
        regions: [{ cells: [[1, 2]], ids: new Set(["a"]), band: 0, u0: 0, u1: 0.1, vLo: 0, vHi: 0.1 }],
        grid: { cols: 48, rows: 24 },
      },
      measure,
    );
    expect(svg).toContain("Interviewee 1");
    expect(svg).toContain('fill-opacity="0.38"');
  });
});

describe("exportFileName", () => {
  it("names the file after what was exported", () => {
    const d = new Date(2026, 10, 28);
    expect(exportFileName("Overlay", true, "png", d)).toBe("emogram-overlay-names-removed-2026-11-28.png");
    expect(exportFileName("Chen Wei's Gram", false, "pdf", d)).toBe("emogram-chen-wei-s-gram-2026-11-28.pdf");
  });
});
