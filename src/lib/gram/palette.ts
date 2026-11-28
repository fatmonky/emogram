/** One colour per Interviewee in the Overlay; chosen to stay distinct on light and dark backgrounds. */
export const INTERVIEWEE_COLORS = [
  "#2f6fdf", "#e07a1f", "#2e9d5b", "#8b5cf6", "#d9467a",
  "#14a0b0", "#a16207", "#64748b", "#c026d3", "#65a30d",
] as const;

export const colorFor = (index: number) => INTERVIEWEE_COLORS[index % INTERVIEWEE_COLORS.length];
