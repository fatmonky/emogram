/**
 * Paper colours a Researcher can give individual Stickies, e.g. to code themes across Grams.
 * The colours belong to the Researcher's reading of a Gram: they are stored apart from the
 * Interviewee's Stickies (grams.sticky_colors), and Interviewees always see yellow.
 * Each is light enough for dark text, and distinct from the yellow Overlay highlight.
 */
export const STICKY_COLORS = {
  yellow: { label: "Yellow", paper: "#ffe98a", edge: "#e8cf5c", ink: "#3a3000" },
  pink: { label: "Pink", paper: "#ffc9dc", edge: "#e89ab6", ink: "#4a1026" },
  blue: { label: "Blue", paper: "#c7e3ff", edge: "#8fbbe8", ink: "#0d2a4a" },
  green: { label: "Green", paper: "#ccf0c2", edge: "#94cf86", ink: "#173d12" },
  orange: { label: "Orange", paper: "#ffd6a8", edge: "#eba866", ink: "#4a2400" },
  lilac: { label: "Lilac", paper: "#e2d4ff", edge: "#b49de8", ink: "#2c1a52" },
} as const;

export type StickyColor = keyof typeof STICKY_COLORS;
export const DEFAULT_STICKY_COLOR: StickyColor = "yellow";
export const STICKY_COLOR_KEYS = Object.keys(STICKY_COLORS) as StickyColor[];

/** Sticky id → colour. Stickies not listed are yellow. */
export type StickyColorMap = Record<string, StickyColor>;

export const isStickyColor = (x: unknown): x is StickyColor =>
  typeof x === "string" && Object.prototype.hasOwnProperty.call(STICKY_COLORS, x);

/** The paper colours for a key, falling back to yellow for anything unknown. */
export const stickyPalette = (key: string | null | undefined) =>
  STICKY_COLORS[isStickyColor(key) ? key : DEFAULT_STICKY_COLOR];

/** CSS variables that recolour the Sticky (or anything paper-coloured) they're set on. */
export function stickyVars(key: string | null | undefined): React.CSSProperties {
  const c = stickyPalette(key);
  return { "--paper": c.paper, "--paper-edge": c.edge, "--paper-ink": c.ink } as React.CSSProperties;
}

/** A new map with one Sticky's colour set; yellow is stored as "no entry". */
export function withStickyColor(map: StickyColorMap, id: string, color: StickyColor): StickyColorMap {
  const next = { ...map };
  if (color === DEFAULT_STICKY_COLOR) delete next[id];
  else next[id] = color;
  return next;
}
