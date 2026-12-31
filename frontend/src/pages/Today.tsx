import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { checkin, getDay, listHabits, listWorksheetTemplates, saveEntry } from "../api";
import { DictationField } from "../components/DictationField";
import { goalText, HabitCheck } from "../components/HabitCheck";
import { habitStyle } from "../lib/habitColor";
import { DayQuote } from "../components/DayQuote";
import { MoodPicker } from "../components/MoodPicker";
import { addDays, longDate, todayLocal } from "../lib/dates";
import { lightFor, slotForNow, useLight } from "../lib/light";
import { useAutosave, type SaveStatus } from "../lib/useAutosave";
import type { Entry, HabitView, Prompt, Quote, Slot } from "../types";

const STATUS: Record<SaveStatus, string> = { idle: "", pending: "Saving…", saving: "Saving…", saved: "Saved", error: "Not saved" };

export default function Today() {
  const [params, setParams] = useSearchParams();
  const today = todayLocal();
  // Without ?date= the page stays on the day it was opened, even if you're still writing after midnight.
  const [openedOn] = useState(todayLocal);
  const date = params.get("date") ?? openedOn;
  const slot: Slot = params.get("slot") === "evening" ? "evening" : params.get("slot") === "morning" ? "morning" : slotForNow();
  useLight(lightFor(slot));

  const go = (next: { date?: string; slot?: Slot }) =>
    setParams({ date: next.date ?? date, slot: next.slot ?? slot }, { replace: !next.date });

  const day = useQuery({ queryKey: ["day", date], queryFn: () => getDay(date) });

  return (
    <main className="page today">
      <header className="day-head">
        <div className="day-nav">
          <button className="quiet" aria-label="Previous day" onClick={() => go({ date: addDays(date, -1) })}>‹</button>
          <h1 className="day-title">{date === today ? "Today" : longDate(date)}</h1>
          <button className="quiet" aria-label="Next day" onClick={() => go({ date: addDays(date, 1) })}>›</button>
          {date !== today && <button className="quiet" onClick={() => go({ date: today })}>Back to today</button>}
        </div>
        {date === today && <p className="day-sub">{longDate(date)}</p>}
        <div className="tabs" role="tablist" aria-label="Check-in">
          {(["morning", "evening"] as Slot[]).map((s) => (
            <button key={s} role="tab" aria-selected={slot === s} className={`tab${slot === s ? " on" : ""}`} onClick={() => go({ slot: s })}>
              {s === "morning" ? "Morning" : "Evening"}
            </button>
          ))}
        </div>
      </header>
      {day.isError && <p className="error-banner" role="alert">Couldn't load this day. Is the server running?</p>}
      {/* Start drafts only from freshly fetched data, never a cached copy that may be stale. */}
      {day.data && day.isFetchedAfterMount && (
        <SlotForm
          key={`${date}-${slot}`}
          date={date}
          slot={slot}
          entry={day.data[slot]}
          quote={day.data.quotes[slot]}
          prompt={day.data[slot]
            ? { id: day.data[slot]!.prompt_id ?? "", text: day.data[slot]!.prompt_text ?? "" }
            : day.data.suggested[slot]}
        />
      )}
    </main>
  );
}

interface Draft { mood: number | null; fields: Record<string, string> }

const FIELD_KEYS: Record<Slot, string[]> = { morning: ["intention", "answer"], evening: ["went_well", "answer"] };

function SlotForm({ date, slot, entry, quote, prompt }: {
  date: string; slot: Slot; entry: Entry | null; quote: Quote | null; prompt: Pick<Prompt, "id" | "text"> | null;
}) {
  const qc = useQueryClient();
  const [draft, setDraft] = useState<Draft>(() => ({
    mood: entry?.mood ?? null,
    fields: Object.fromEntries(FIELD_KEYS[slot].map((k) => [k, entry?.fields[k] ?? ""])),
  }));
  const { status, error, schedule, flush } = useAutosave((d: Draft) =>
    saveEntry(date, slot, {
      mood: d.mood,
      fields: { ...(entry?.fields ?? {}), ...d.fields },
      prompt_id: prompt?.id || "custom",
      prompt_text: prompt?.text || "",
    }).then((saved) => qc.setQueryData(["day", date], (old: unknown) => old && { ...(old as object), [slot]: saved })),
  );

  const update = (patch: Partial<Draft>) => {
    const next = { ...draft, ...patch, fields: { ...draft.fields, ...(patch.fields ?? {}) } };
    setDraft(next);
    schedule(next);
  };
  const field = (key: string) => ({
    value: draft.fields[key] ?? "",
    onChange: (v: string) => update({ fields: { [key]: v } }),
    onBlur: () => void flush(),
  });

  return (
    <section className="slot stack" aria-label={slot === "morning" ? "Morning check-in" : "Evening check-in"}>
      <p className="status" aria-live="polite">
        {STATUS[status]}{error && <span className="error-banner"> ({error})</span>}
      </p>
      {quote && <DayQuote quote={quote} />}
      <MoodPicker value={draft.mood} onChange={(mood) => update({ mood })} />
      {slot === "morning" && (
        <DictationField label="Intention" hint="What do you want today to be about?" {...field("intention")} />
      )}
      {slot === "evening" && <Habits date={date} editable />}
      {slot === "evening" && <DictationField label="What went well" multiline {...field("went_well")} />}
      {prompt && (
        <div className="prompt-block">
          <p className="prompt" id={`prompt-${slot}`}>{prompt.text}</p>
          <DictationField label="Your answer" multiline {...field("answer")} />
          <WorksheetLink promptId={prompt.id} date={date} slot={slot} />
        </div>
      )}
      {slot === "morning" && <Habits date={date} />}
      {slot === "evening" && (
        <p className="thought-link">
          Had a hard moment today?{" "}
          <Link to={`/thought/new?date=${date}&entry=${date}_evening`}>Open a thought record</Link>
        </p>
      )}
    </section>
  );
}

/** Offers the worksheet that goes with this prompt, if there is one. */
function WorksheetLink({ promptId, date, slot }: { promptId: string; date: string; slot: Slot }) {
  const templates = useQuery({ queryKey: ["worksheet-templates"], queryFn: listWorksheetTemplates, staleTime: Infinity });
  const match = templates.data?.find((t) => t.prompts.includes(promptId));
  if (!match) return null;
  return (
    <p className="thought-link">
      Want to go further?{" "}
      <Link to={`/worksheets/new/${match.id}?date=${date}&entry=${date}_${slot}`}>Open {match.name}</Link>
    </p>
  );
}

function Habits({ date, editable = false }: { date: string; editable?: boolean }) {
  const qc = useQueryClient();
  const habits = useQuery({ queryKey: ["habits", date], queryFn: () => listHabits(date) });
  const save = useMutation({
    mutationFn: ({ id, value }: { id: string; value: number }) => checkin(id, date, value),
    onSuccess: (view) => qc.setQueryData<HabitView[]>(["habits", date], (old) => old?.map((h) => (h.id === view.id ? view : h))),
  });
  if (!habits.data?.length) {
    return editable ? <p className="empty">No habits yet. <Link to="/habits">Add one</Link> to check it off here.</p> : null;
  }
  const groups = [
    { title: "Good habits", rows: habits.data.filter((h) => h.polarity !== "bad") },
    { title: "Bad habits", rows: habits.data.filter((h) => h.polarity === "bad") },
  ].filter((g) => g.rows.length > 0);
  return (
    <div className="habits-today">
      {groups.map((g) => (
        <section key={g.title} className="habit-group">
          <h2>{g.title}</h2>
          {editable ? (
            <ul className="habit-list">
              {g.rows.map((h) => <HabitCheck key={h.id} habit={h} onValue={(value) => save.mutate({ id: h.id, value })} />)}
            </ul>
          ) : (
            <ul className="habit-preview">
              {g.rows.map((h) => (
                <li key={h.id} style={habitStyle(h)}><span>{h.name}</span> <span className="habit-goal">{goalText(h)}</span></li>
              ))}
            </ul>
          )}
        </section>
      ))}
      {save.isError && <p className="error-banner" role="alert">That check-in wasn't saved. Try again.</p>}
    </div>
  );
}
