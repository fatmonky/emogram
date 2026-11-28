import { z } from "zod";

/**
 * A Sticky on a Gram. The pin (u, v) is the data: u runs 0 (the Interviewee's own start)
 * to 1 (now); v runs -1 (unhappy) through 0 (neutral) to 1 (smiley).
 * The note's box is placed relative to the pin in chart units (see geometry.ts), so the
 * note can sit away from its pin; a line joins them.
 */
export const StickySchema = z.object({
  id: z.string().min(1).max(40),
  u: z.number().min(0).max(1),
  v: z.number().min(-1).max(1),
  text: z.string().max(4000),
  w: z.number().min(30).max(1200),
  h: z.number().min(24).max(800),
  ox: z.number().min(-1400).max(1400),
  oy: z.number().min(-900).max(900),
  hidden: z.boolean(),
  z: z.number().int().min(0),
});
export type Sticky = z.infer<typeof StickySchema>;

export const MAX_STICKIES = 150;

/** What the editor autosaves. */
export const GramDocSchema = z.object({
  startLabel: z.string().max(200),
  stickies: z.array(StickySchema).max(MAX_STICKIES),
  curveOn: z.boolean(),
  pinsOnly: z.boolean(),
});
export type GramDoc = z.infer<typeof GramDocSchema>;

export type Pin = { u: number; v: number; text?: string };
