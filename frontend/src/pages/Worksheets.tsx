import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import { listWorksheets, listWorksheetTemplates } from "../api";
import { addDays, todayLocal } from "../lib/dates";
import { usePageLight } from "../lib/pageLight";
import { worksheetTitle } from "../lib/worksheets";

export default function Worksheets() {
  usePageLight();
  const today = todayLocal();
  const start = addDays(today, -89);
  const templates = useQuery({ queryKey: ["worksheet-templates"], queryFn: listWorksheetTemplates, staleTime: Infinity });
  const recent = useQuery({ queryKey: ["worksheets", start, today], queryFn: () => listWorksheets(start, today) });

  return (
    <main className="page worksheets">
      <h1>Worksheets</h1>
      <p className="lede">Short guided exercises for when a thought or habit needs more than a prompt.</p>

      <section aria-labelledby="start-one">
        <h2 id="start-one">Start one</h2>
        {templates.isError && <p role="alert" className="error-banner">The worksheets couldn't be loaded.</p>}
        <ul className="sheet-list">
          <li>
            <Link to="/thought/new">Thought record</Link>
            <p>For one upsetting moment you want to look at from a few angles.</p>
          </li>
          {templates.data?.map((t) => (
            <li key={t.id}>
              <Link to={`/worksheets/new/${t.id}`}>{t.name}</Link>
              <p>{t.when}</p>
            </li>
          ))}
        </ul>
      </section>

      <section aria-labelledby="recent">
        <h2 id="recent">Last 90 days</h2>
        {recent.isError && <p role="alert" className="error-banner">Your saved worksheets couldn't be loaded.</p>}
        {recent.data && templates.data && (recent.data.length === 0
          ? <p className="empty">Nothing yet. Worksheets you save show up here and in History.</p>
          : (
            <ul className="sheet-list">
              {[...recent.data].reverse().map((w) => {
                const { name, subject } = worksheetTitle(w, templates.data);
                return (
                  <li key={w.id}>
                    <Link to={`/worksheets/${w.id}`}>{subject || name}</Link>
                    <p>{subject ? `${name}, ${w.date}` : w.date}</p>
                  </li>
                );
              })}
            </ul>
          ))}
      </section>
    </main>
  );
}
