import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Link } from "react-router-dom";
import { listEntries, listThoughts } from "../api";
import { addDays, parseDate, toDateStr, todayLocal } from "../lib/dates";
import { usePageLight } from "../lib/pageLight";

function monthBounds(month: string) { // month = YYYY-MM
  const first = `${month}-01`;
  const d = parseDate(first);
  const last = toDateStr(new Date(d.getFullYear(), d.getMonth() + 1, 0));
  return { first, last };
}

export default function History() {
  usePageLight();
  const today = todayLocal();
  const [month, setMonth] = useState(today.slice(0, 7));
  const { first, last } = monthBounds(month);
  const entries = useQuery({ queryKey: ["entries", first, last], queryFn: () => listEntries(first, last) });
  const thoughts = useQuery({ queryKey: ["thoughts", first, last], queryFn: () => listThoughts(first, last) });

  const shift = (n: number) => {
    const d = parseDate(first);
    setMonth(toDateStr(new Date(d.getFullYear(), d.getMonth() + n, 1)).slice(0, 7));
  };
  const lead = (parseDate(first).getDay() + 6) % 7; // Monday-first
  const days: string[] = [];
  for (let d = first; d <= last; d = addDays(d, 1)) days.push(d);
  const title = parseDate(first).toLocaleDateString(undefined, { month: "long", year: "numeric" });

  return (
    <main className="page history">
      <div className="row month-nav">
        <button className="quiet" aria-label="Previous month" onClick={() => shift(-1)}>‹</button>
        <h1>{title}</h1>
        <button className="quiet" aria-label="Next month" onClick={() => shift(1)}>›</button>
      </div>
      <ul className="cal-legend">
        <li><span className="dot morning" />Morning</li>
        <li><span className="dot evening" />Evening</li>
        <li><span className="dot thought" />Thought record</li>
      </ul>
      <ol className="calendar">
        {["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"].map((d) => <li key={d} className="cal-dow" aria-hidden="true">{d}</li>)}
        {Array.from({ length: lead }, (_, i) => <li key={`x${i}`} className="cal-pad" aria-hidden="true" />)}
        {days.map((d) => {
          const es = entries.data?.filter((e) => e.date === d) ?? [];
          const m = es.find((e) => e.slot === "morning"), ev = es.find((e) => e.slot === "evening");
          const tr = thoughts.data?.some((t) => t.date === d);
          const mood = ev?.mood ?? m?.mood;
          const parts = [m && "morning", ev && "evening", tr && "thought record"].filter(Boolean).join(", ");
          return (
            <li key={d} className={`cal-day${d === today ? " today" : ""}${d > today ? " future" : ""}`}>
              <Link to={`/?date=${d}`} aria-label={`${d}${parts ? `: ${parts}` : ""}${mood ? `, mood ${mood}` : ""}`}>
                <span className="cal-num">{Number(d.slice(8))}</span>
                {mood != null && <span className="cal-mood">{mood}</span>}
                <span className="cal-dots">
                  {m && <span className="dot morning" />}{ev && <span className="dot evening" />}{tr && <span className="dot thought" />}
                </span>
              </Link>
            </li>
          );
        })}
      </ol>
      <section className="month-thoughts">
        <h2>Thought records this month</h2>
        {thoughts.data?.length ? (
          <ul>
            {thoughts.data.map((t) => (
              <li key={t.id}><Link to={`/thought/${t.id}`}><span className="habit-goal">{t.date}</span> {t.automatic_thought}</Link></li>
            ))}
          </ul>
        ) : <p className="empty">None this month.</p>}
      </section>
    </main>
  );
}
