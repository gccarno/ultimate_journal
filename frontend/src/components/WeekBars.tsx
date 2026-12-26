import { fmt } from "./HabitCheck";
import { parseDate } from "../lib/dates";
import { habitStyle } from "../lib/habitColor";
import type { HabitTrend, Trend, WeekFigure } from "../types";

const TREND: Record<Trend, { mark: string; text: string }> = {
  better: { mark: "↗", text: "Getting better" },
  worse: { mark: "↘", text: "Slipping" },
  steady: { mark: "→", text: "Steady" },
  up: { mark: "↑", text: "Up" },
  down: { mark: "↓", text: "Down" },
  early: { mark: "", text: "Too early to tell" },
};
const short = (d: string) => parseDate(d).toLocaleDateString(undefined, { month: "short", day: "numeric" });

export function figureText(h: HabitTrend, f: WeekFigure | null): string {
  if (!f) return "Not started";
  if (h.measure === "total") return `${fmt(f.value)}${h.unit ? ` ${h.unit}` : ""}`;
  if (h.measure === "slips") return `${f.value} slip ${f.value === 1 ? "day" : "days"}, ${f.of} allowed`;
  return `${f.value} of ${f.of}${h.polarity === "bad" ? " clean" : ""}`;
}

/** Each habit's last eight weeks as small bars, with the reviewed week in full color. */
export function WeekBars({ habits, finished }: { habits: HabitTrend[]; finished: boolean }) {
  const mondays = habits.length ? habits[0].weeks.length : 0;
  return (
    <div className="week-bars">
      <ul>
        {habits.map((h) => {
          const most = Math.max(...h.weeks.map((w) => w?.value ?? 0), 1e-9);
          const share = (w: WeekFigure) => (h.measure === "goal" ? w.value / (w.of || 1) : h.measure === "slips" ? w.value / 7 : w.value / most);
          const now = h.weeks[h.weeks.length - 1];
          return (
            <li key={h.habit_id} style={habitStyle(h)}>
              <span className="week-name">
                {h.name}
                {h.measure === "slips" && <span className="week-note">Slip days, so lower is better</span>}
              </span>
              <span className="week-strip" aria-hidden="true">
                {h.weeks.map((w, i) => (
                  <span key={i} className="week-slot" title={w ? `Week of ${short(w.week)}: ${figureText(h, w)}` : "Before this habit began"}>
                    {w && <span className={`week-bar${i === mondays - 1 ? " now" : ""}`} style={{ height: `${Math.min(share(w), 1) * 100}%` }} />}
                  </span>
                ))}
              </span>
              <span className="week-now">{figureText(h, now)}</span>
              <span className="week-trend">
                {h.trend ? <><span aria-hidden="true">{TREND[h.trend].mark}</span> {TREND[h.trend].text}</> : finished ? "" : "So far"}
              </span>
            </li>
          );
        })}
      </ul>
      <details className="table-view">
        <summary>Show as a table</summary>
        <div className="table-scroll">
          <table>
            <thead><tr><th scope="col">Week of</th>{habits.map((h) => <th scope="col" key={h.habit_id}>{h.name}</th>)}</tr></thead>
            <tbody>
              {Array.from({ length: mondays }, (_, i) => (
                <tr key={i}>
                  <th scope="row">{(() => { const w = habits.map((h) => h.weeks[i]).find(Boolean); return w ? short(w.week) : "–"; })()}</th>
                  {habits.map((h) => <td key={h.habit_id}>{h.weeks[i] ? figureText(h, h.weeks[i]) : "–"}</td>)}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </details>
    </div>
  );
}
