/** Habit swatches: names match backend `app.core.habits.SWATCHES`; values live in styles.css (`--habit-<name>`). */
export const SWATCHES = ["green", "red", "amber", "blue", "teal", "purple", "pink", "slate"] as const;
export type Swatch = (typeof SWATCHES)[number];

/** The swatch a habit shows: its chosen color, or green for good and red for bad (also for unknown names). */
export function habitColor(h: { polarity: "good" | "bad"; color: string | null }): Swatch {
  if (h.color && (SWATCHES as readonly string[]).includes(h.color)) return h.color as Swatch;
  return h.polarity === "bad" ? "red" : "green";
}

/** Inline style that sets `--habit` for a habit's stripe, ticks and bars. */
export const habitStyle = (h: { polarity: "good" | "bad"; color: string | null }) =>
  ({ "--habit": `var(--habit-${habitColor(h)})` }) as React.CSSProperties;
