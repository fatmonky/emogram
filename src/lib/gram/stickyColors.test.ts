import { describe, expect, it } from "vitest";
import { isStickyColor, stickyPalette, withStickyColor } from "./stickyColors";

describe("Sticky colours", () => {
  it("stores yellow as no entry, so the default needs no data", () => {
    const blue = withStickyColor({}, "a", "blue");
    expect(blue).toEqual({ a: "blue" });
    expect(withStickyColor(blue, "a", "yellow")).toEqual({});
  });

  it("only accepts its own colours, and falls back to yellow", () => {
    expect(isStickyColor("pink")).toBe(true);
    expect(isStickyColor("toString")).toBe(false);
    expect(isStickyColor("#ff0000")).toBe(false);
    expect(stickyPalette("nonsense")).toEqual(stickyPalette("yellow"));
  });
});
