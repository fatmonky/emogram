"use client";

import { EXPORT_FONT, EXPORT_SIZE } from "./svg";
import type { Measure } from "./text";

let ctx: CanvasRenderingContext2D | null = null;
/** Measures text with the same system font the export uses. */
export const canvasMeasure: Measure = (text, size, weight = 400) => {
  ctx ??= document.createElement("canvas").getContext("2d")!;
  ctx.font = `${weight} ${size}px ${EXPORT_FONT}`;
  return ctx.measureText(text).width;
};

export const svgDataUrl = (svg: string) => "data:image/svg+xml;charset=utf-8," + encodeURIComponent(svg);

function rasterize(svg: string, scale = 2): Promise<HTMLCanvasElement> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.onload = () => {
      const c = document.createElement("canvas");
      c.width = EXPORT_SIZE.W * scale;
      c.height = EXPORT_SIZE.H * scale;
      const x = c.getContext("2d")!;
      x.fillStyle = "#ffffff";
      x.fillRect(0, 0, c.width, c.height);
      x.drawImage(img, 0, 0, c.width, c.height);
      resolve(c);
    };
    img.onerror = () => reject(new Error("Couldn't draw the image."));
    img.src = svgDataUrl(svg);
  });
}

const toBlob = (c: HTMLCanvasElement, type: string) =>
  new Promise<Blob>((res, rej) => c.toBlob((b) => (b ? res(b) : rej(new Error("Couldn't encode the image."))), type, 0.92));

export type ExportFormat = "png" | "jpg" | "svg" | "pdf";

export async function renderExport(svg: string, format: ExportFormat): Promise<Blob> {
  if (format === "svg") return new Blob([svg], { type: "image/svg+xml" });
  const canvas = await rasterize(svg);
  if (format === "png") return toBlob(canvas, "image/png");
  if (format === "jpg") return toBlob(canvas, "image/jpeg");
  // PDF: the image on an A4 landscape page, with a margin.
  const { jsPDF } = await import("jspdf");
  const doc = new jsPDF({ orientation: "landscape", unit: "pt", format: "a4" });
  const pw = doc.internal.pageSize.getWidth(), ph = doc.internal.pageSize.getHeight();
  const w = pw - 48, h = (w * EXPORT_SIZE.H) / EXPORT_SIZE.W;
  doc.addImage(canvas, "PNG", 24, (ph - h) / 2, w, h);
  return doc.output("blob");
}

export function downloadBlob(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob);
  const a = Object.assign(document.createElement("a"), { href: url, download: filename });
  document.body.append(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 5000);
}
