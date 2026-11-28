/**
 * Shrinks (or grows) an element's font so its text fits the box. Returns true if the text
 * still overflows at the smallest size, so the note can scroll and show "…more".
 */
export function fitFont(el: HTMLElement, min = 10, max = 30): boolean {
  let lo = min, hi = max;
  while (lo < hi) {
    const mid = Math.ceil((lo + hi) / 2);
    el.style.fontSize = mid + "px";
    if (el.scrollHeight <= el.clientHeight + 1 && el.scrollWidth <= el.clientWidth + 1) lo = mid;
    else hi = mid - 1;
  }
  el.style.fontSize = lo + "px";
  return el.scrollHeight > el.clientHeight + 1;
}

/** Height a note needs to show its text at a readable size, widening first (chart units). */
export function sizeToFit(text: string, current: { w: number; h: number }, limits: { maxW: number; maxH: number }, scale: number) {
  const m = document.createElement("div");
  m.style.cssText =
    "position:absolute;visibility:hidden;left:-9999px;top:0;box-sizing:border-box;padding:14px 8px 6px;" +
    "font-family:var(--body);font-size:15px;font-weight:500;line-height:1.15;white-space:pre-wrap;overflow-wrap:break-word;";
  document.body.append(m);
  m.textContent = (text || " ") + "​";
  let w = Math.min(Math.max(current.w, 170), limits.maxW);
  let h = current.h;
  for (;;) {
    m.style.width = w * scale + "px";
    h = (m.offsetHeight + 4) / scale;
    if (h <= Math.min(limits.maxH, w * 0.9) || w >= limits.maxW) break;
    w = Math.min(limits.maxW, w + 40);
  }
  m.remove();
  return { w, h: Math.max(34, Math.min(h, limits.maxH)) };
}
