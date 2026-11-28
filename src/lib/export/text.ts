/** Measures text width in pixels for a font size and weight. Browser: canvas. Tests: a stub. */
export type Measure = (text: string, size: number, weight?: number) => number;

/** Word-wraps text to a width. Words wider than the line are split by character. */
export function wrap(text: string, size: number, maxW: number, measure: Measure, weight = 400): string[] {
  const out: string[] = [];
  for (const para of String(text).split("\n")) {
    const words = para
      .split(/\s+/)
      .filter(Boolean)
      .flatMap((w) => {
        if (measure(w, size, weight) <= maxW) return [w];
        const parts: string[] = [];
        let cur = "";
        for (const ch of w) {
          if (cur && measure(cur + ch, size, weight) > maxW) {
            parts.push(cur);
            cur = ch;
          } else cur += ch;
        }
        if (cur) parts.push(cur);
        return parts;
      });
    let line = "";
    for (const w of words) {
      const t = line ? line + " " + w : w;
      if (line && measure(t, size, weight) > maxW) {
        out.push(line);
        line = w;
      } else line = t;
    }
    out.push(line);
  }
  return out;
}

/** Keeps at most n lines, ending the last with "…" if anything was cut. */
export function clip(lines: string[], n: number, size: number, maxW: number, measure: Measure, weight = 400): string[] {
  if (lines.length <= n) return lines;
  const kept = lines.slice(0, n);
  let last = kept[n - 1];
  while (last && measure(last + "…", size, weight) > maxW) last = last.slice(0, -1);
  kept[n - 1] = last.trimEnd() + "…";
  return kept;
}

/** The largest font size (maxSize down to minSize) at which the text fits the box; clips at minSize. */
export function fitText(
  text: string,
  box: { w: number; h: number },
  measure: Measure,
  { maxSize = 22, minSize = 10, lineHeight = 1.18, weight = 500, pad = 9 } = {},
): { size: number; lines: string[]; lineHeight: number; clipped: boolean } {
  const maxW = box.w - 2 * pad, maxH = box.h - 2 * pad;
  for (let size = maxSize; size >= minSize; size--) {
    const lines = wrap(text, size, maxW, measure, weight);
    if (lines.length * size * lineHeight <= maxH) return { size, lines, lineHeight: size * lineHeight, clipped: false };
  }
  const lh = minSize * lineHeight;
  const all = wrap(text, minSize, maxW, measure, weight);
  const lines = clip(all, Math.max(1, Math.floor(maxH / lh)), minSize, maxW, measure, weight);
  return { size: minSize, lines, lineHeight: lh, clipped: lines.length < all.length || all.length > lines.length };
}

export const esc = (s: string) =>
  String(s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]!);
