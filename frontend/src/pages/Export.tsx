import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { exportMarkdown, importJson, jsonBackupUrl, markdownUrl } from "../api";
import { addDays, todayLocal } from "../lib/dates";
import { usePageLight } from "../lib/pageLight";

const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`;

export default function Export() {
  usePageLight();
  const qc = useQueryClient();
  const today = todayLocal();
  const [start, setStart] = useState(addDays(today, -6));
  const [end, setEnd] = useState(today);
  const [copyMsg, setCopyMsg] = useState("");
  const [restoreMsg, setRestoreMsg] = useState("");
  const [restoreErr, setRestoreErr] = useState("");

  const presets: [string, () => void][] = [
    ["Last 7 days", () => { setStart(addDays(today, -6)); setEnd(today); }],
    ["Last 30 days", () => { setStart(addDays(today, -29)); setEnd(today); }],
    ["This month", () => { setStart(`${today.slice(0, 8)}01`); setEnd(today); }],
  ];
  const badRange = start > end;

  const copy = async () => {
    setCopyMsg("");
    try {
      const text = await exportMarkdown(start, end);
      await navigator.clipboard.writeText(text);
      setCopyMsg("Copied. Paste it into your AI assistant and ask for a summary.");
    } catch (e) {
      setCopyMsg(`Couldn't copy: ${e instanceof Error ? e.message : e}`);
    }
  };

  const restore = async (file: File | undefined) => {
    setRestoreMsg(""); setRestoreErr("");
    if (!file) return;
    try {
      const { imported: n } = await importJson(JSON.parse(await file.text()));
      await qc.invalidateQueries(); // every cached day, habit and record may have changed
      setRestoreMsg(`Restored ${plural(n.entries, "entry", "entries")}, ${plural(n.habits, "habit")}, ` +
        `${plural(n.checkins, "check-in")}, ${plural(n.thought_records, "thought record")} and ${plural(n.prompts, "custom prompt")}.`);
    } catch (e) {
      setRestoreErr(`That file couldn't be restored: ${e instanceof Error ? e.message : e}`);
    }
  };

  return (
    <main className="page export">
      <h1>Export</h1>
      <section className="stack">
        <div>
          <h2>For an AI summary</h2>
          <p className="lede">Your entries, habits and thought records for a date range, as Markdown laid out for an AI to read.</p>
        </div>
        <div className="row">
          {presets.map(([label, fn]) => <button key={label} type="button" onClick={fn}>{label}</button>)}
        </div>
        <div className="row">
          <label htmlFor="ex-from">From</label>
          <input id="ex-from" type="date" value={start} max={end} onChange={(e) => setStart(e.target.value)} />
          <label htmlFor="ex-to">To</label>
          <input id="ex-to" type="date" value={end} min={start} onChange={(e) => setEnd(e.target.value)} />
        </div>
        {badRange && <p role="alert" className="error-banner">The start date is after the end date.</p>}
        <div className="row">
          <button type="button" className="primary" onClick={copy} disabled={badRange}>Copy to clipboard</button>
          <a className="button" href={markdownUrl(start, end)} download aria-disabled={badRange}>Download Markdown</a>
        </div>
        <p className="status" aria-live="polite">{copyMsg}</p>
      </section>

      <section className="stack backup">
        <div>
          <h2>Backup</h2>
          <p className="lede">Everything in one JSON file. Restoring adds the file's records back, replacing any with the same id.</p>
        </div>
        <div className="row">
          <a className="button" href={jsonBackupUrl} download="journal-backup.json">Download JSON backup</a>
          <label className="button" htmlFor="restore">Restore from a JSON backup</label>
          <input id="restore" className="sr-only" type="file" accept="application/json,.json"
            onChange={(e) => { void restore(e.target.files?.[0]); e.target.value = ""; }} />
        </div>
        <p className="status" aria-live="polite">{restoreMsg}</p>
        {restoreErr && <p role="alert" className="error-banner">{restoreErr}</p>}
      </section>
    </main>
  );
}
