import { DEFAULT_STICKY, defaultOffset } from "@/lib/gram/geometry";
import type { Sticky } from "@/lib/gram/types";

const note = (id: string, u: number, v: number, text: string, extra: Partial<Sticky> = {}): Sticky => ({
  id, u, v, text, ...DEFAULT_STICKY, ...defaultOffset(u, v, DEFAULT_STICKY.w, DEFAULT_STICKY.h), hidden: false, z: 1, ...extra,
});

/** The example Gram shown in the walkthrough. Made up; not anyone's real Gram. */
export const EXAMPLE_GRAM = {
  startLabel: "When I joined, Mar 2023",
  stickies: [
    note("e1", 0.03, 0.6, "Got the offer email. Over the moon"),
    note("e2", 0.2, -0.62, "No laptop for the whole first week", { ox: 30, oy: -250 }),
    note("e3", 0.38, 0.12, ""),
    note("e4", 0.58, 0.55, "Shipped my first project with the team"),
    note("e5", 0.8, -0.35, "Reorg announced. Lots of uncertainty"),
    note("e6", 1, 0.2, "Settling in again"),
  ],
};
