import { useEffect, useId, useState } from "react";
import { habitStyle } from "../lib/habitColor";
import type { HabitView } from "../types";

type GoalFields = Pick<HabitView, "kind" | "target" | "unit" | "frequency" | "per_week" | "polarity">;

const amount = (h: GoalFields) => `${fmt(h.target!)} ${h.unit ?? ""}`.trim();

/** One line describing what the habit asks for. */
export function goalText(h: GoalFields): string {
  if (h.kind === "numeric" && h.target == null) return h.unit ? `Tracking ${h.unit}` : "Tracking only";
  if (h.polarity === "bad") {
    const limit = h.kind === "numeric" ? `At most ${amount(h)} a day` : "Avoid it";
    if (h.frequency !== "weekly") return h.kind === "numeric" ? limit : "Avoid it every day";
    const n = h.per_week ?? 0;
    const slips = n === 0 ? "no slip days" : `at most ${n} slip ${n === 1 ? "day" : "days"} a week`;
    return h.kind === "numeric" ? `${limit}, ${slips}` : `Avoid it: ${slips}`;
  }
  if (h.frequency === "weekly") {
    const times = `${h.per_week} ${h.per_week === 1 ? "time" : "times"} a week`;
    return h.kind === "numeric" ? `${amount(h)}, ${times}` : times;
  }
  return h.kind === "numeric" ? `${amount(h)} a day` : "Every day";
}

/** Streak or total line for Today, or null when there is nothing to show yet. */
export function progressText(h: HabitView): string | null {
  if (!h.has_goal) return `${fmt(h.total_7d)}${h.unit ? ` ${h.unit}` : ""} in the last 7 days`;
  const n = h.streak ?? 0;
  if (n <= 0) return null;
  const weekly = h.frequency === "weekly";
  if (h.polarity === "bad") return `${n} clean ${weekly ? (n === 1 ? "week" : "weeks") : (n === 1 ? "day" : "days")}`;
  return `${n} ${weekly ? "wk" : "day"} streak`;
}

export const fmt = (n: number) => (Number.isInteger(n) ? String(n) : n.toFixed(1));

interface Props { habit: HabitView; onValue: (v: number) => void }

export function HabitCheck({ habit, onValue }: Props) {
  const id = useId();
  const [text, setText] = useState(habit.value_today == null ? "" : String(habit.value_today));
  useEffect(() => setText(habit.value_today == null ? "" : String(habit.value_today)), [habit.value_today]);
  const bad = habit.polarity === "bad";
  // A slip is never shown as an achievement: only a good habit gets the met styling.
  const met = !bad && habit.has_goal && habit.met_today;
  const progress = progressText(habit);

  const commit = () => {
    const v = text.trim() === "" ? 0 : Number(text);
    if (Number.isFinite(v) && v >= 0 && v !== (habit.value_today ?? 0)) onValue(v);
  };

  return (
    <li className={`habit-check${met ? " met" : ""}${bad ? " bad" : ""}`} style={habitStyle(habit)}>
      {habit.kind === "boolean" ? (
        <label className="habit-bool">
          <input type="checkbox" checked={(habit.value_today ?? 0) >= 1}
            aria-label={bad ? `${habit.name}: slipped` : undefined}
            onChange={(e) => onValue(e.target.checked ? 1 : 0)} />
          <span>{habit.name}</span>
          {bad && <span className="habit-slip" aria-hidden="true">Slipped</span>}
        </label>
      ) : (
        <div className="habit-num">
          <label htmlFor={id}>{habit.name}</label>
          <input
            id={id}
            type="number"
            inputMode="decimal"
            min={0}
            value={text}
            onChange={(e) => setText(e.target.value)}
            onBlur={commit}
            onKeyDown={(e) => e.key === "Enter" && commit()}
          />
          {habit.target != null
            ? <span className="habit-target">/ {bad ? "limit " : ""}{fmt(habit.target)}{habit.unit ? ` ${habit.unit}` : ""}</span>
            : habit.unit && <span className="habit-target">{habit.unit}</span>}
        </div>
      )}
      <span className="habit-meta">
        {met && <span className="habit-done" aria-label="Goal met">✓</span>}
        {progress && <span title={habit.has_goal ? "Current streak" : undefined}>{progress}</span>}
      </span>
    </li>
  );
}
