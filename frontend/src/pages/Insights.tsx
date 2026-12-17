import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { getInsights } from "../api";
import { fmt } from "../components/HabitCheck";
import { Bars, MoodChart } from "../components/MoodChart";
import { habitColor, habitStyle } from "../lib/habitColor";
import { addDays, todayLocal } from "../lib/dates";
import { usePageLight } from "../lib/pageLight";

const RANGES = [7, 30, 90];

export default function Insights() {
  usePageLight();
  const today = todayLocal();
  const [days, setDays] = useState(30);
  const start = addDays(today, -(days - 1));
  const q = useQuery({ queryKey: ["insights", start, today], queryFn: () => getInsights(start, today) });
  const d = q.data;
  const shift = d?.emotion_shift;

  return (
    <main className="page insights">
      <h1>Insights</h1>
      <div className="row range" role="group" aria-label="Date range">
        {RANGES.map((n) => (
          <button key={n} type="button" aria-pressed={days === n} className={days === n ? "on" : ""} onClick={() => setDays(n)}>
            Last {n} days
          </button>
        ))}
      </div>
      {q.isError && <p role="alert" className="error-banner">Couldn't load insights.</p>}
      {d && (
        <div className="stack">
          {d.mood.length ? <MoodChart data={d.mood} start={start} end={today} /> :
            <p className="empty">No mood ratings in this range yet. Rate your mood in a check-in to see it here.</p>}

          {shift && shift.records > 0 && (
            <p className="shift-tile">
              <span className="shift-num">{Math.round(shift.avg_before!)} → {Math.round(shift.avg_after!)}</span>
              <span>Average emotion strength before and after {shift.records === 1 ? "your thought record" : `your ${shift.records} thought records`}</span>
            </p>
          )}

          {d.habits.length > 0 && (
            <Bars title="Habit goals met" rows={d.habits.map((h) => ({
              key: h.habit_id, label: h.name, value: h.met, max: h.possible,
              text: `${h.met} of ${h.possible} ${h.polarity === "bad" ? "clean " : ""}(${Math.round(h.rate * 100)}%)`,
              color: `var(--habit-${habitColor(h)})`,
            }))} />
          )}

          {d.habit_totals.length > 0 && (
            <figure className="chart totals">
              <figcaption>Totals for tracked habits</figcaption>
              <ul>
                {d.habit_totals.map((t) => (
                  <li key={t.habit_id} style={habitStyle(t)}>
                    <span>{t.name}</span> <span className="bar-value">{fmt(t.total)}{t.unit ? ` ${t.unit}` : ""}</span>
                  </li>
                ))}
              </ul>
            </figure>
          )}

          {d.distortions.length > 0 ? (
            <Bars title="Thinking traps you noticed most" rows={d.distortions.map((t) => ({
              key: t.id, label: t.name, value: t.count, max: d.distortions[0].count,
              text: `${t.count} ${t.count === 1 ? "time" : "times"}`,
            }))} />
          ) : <p className="empty">Thinking traps you pick in thought records will be counted here.</p>}
        </div>
      )}
    </main>
  );
}
