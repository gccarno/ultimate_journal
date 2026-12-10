import { useEffect, useId, useState } from "react";
import type { HabitView } from "../types";

export function goalText(h: Pick<HabitView, "kind" | "target" | "unit" | "frequency" | "per_week">): string {
  if (h.frequency === "weekly") {
    const times = `${h.per_week} ${h.per_week === 1 ? "time" : "times"} a week`;
    return h.kind === "numeric" ? `${fmt(h.target!)} ${h.unit ?? ""}`.trim() + `, ${times}` : times;
  }
  return h.kind === "numeric" ? `${fmt(h.target!)} ${h.unit ?? ""}`.trim() + " a day" : "Every day";
}

export const fmt = (n: number) => (Number.isInteger(n) ? String(n) : n.toFixed(1));

interface Props { habit: HabitView; onValue: (v: number) => void }

export function HabitCheck({ habit, onValue }: Props) {
  const id = useId();
  const [text, setText] = useState(habit.value_today == null ? "" : String(habit.value_today));
  useEffect(() => setText(habit.value_today == null ? "" : String(habit.value_today)), [habit.value_today]);

  const commit = () => {
    const v = text.trim() === "" ? 0 : Number(text);
    if (Number.isFinite(v) && v >= 0 && v !== (habit.value_today ?? 0)) onValue(v);
  };

  return (
    <li className={`habit-check${habit.met_today ? " met" : ""}`}>
      {habit.kind === "boolean" ? (
        <label className="habit-bool">
          <input type="checkbox" checked={habit.met_today} onChange={(e) => onValue(e.target.checked ? 1 : 0)} />
          <span>{habit.name}</span>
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
          <span className="habit-target">/ {fmt(habit.target!)}{habit.unit ? ` ${habit.unit}` : ""}</span>
        </div>
      )}
      <span className="habit-meta">
        {habit.met_today && <span className="habit-done" aria-label="Goal met">✓</span>}
        {habit.streak > 0 && <span title="Current streak">{habit.streak} {habit.frequency === "weekly" ? "wk" : "day"} streak</span>}
      </span>
    </li>
  );
}
