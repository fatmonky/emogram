"use client";

import { STICKY_COLORS, STICKY_COLOR_KEYS, stickyVars, type StickyColor } from "@/lib/gram/stickyColors";

/** A row of paper swatches for colouring one Sticky. */
export function StickyColorPicker({ value, onChange, disabled }: {
  value: StickyColor;
  onChange: (c: StickyColor) => void;
  disabled?: boolean;
}) {
  return (
    <div className="swatch-row" role="radiogroup" aria-label="Sticky colour">
      {STICKY_COLOR_KEYS.map((k) => (
        <button
          key={k}
          type="button"
          role="radio"
          aria-checked={value === k}
          aria-label={STICKY_COLORS[k].label}
          title={STICKY_COLORS[k].label}
          className="swatch-btn"
          style={stickyVars(k)}
          disabled={disabled}
          onClick={() => onChange(k)}
        />
      ))}
    </div>
  );
}
