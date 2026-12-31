import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useId, useState, type FormEvent } from "react";
import { createQuote, deleteQuote, listQuotes, patchQuote, type QuoteText } from "../api";
import { credit } from "../components/DayQuote";
import { todayLocal } from "../lib/dates";
import { usePageLight } from "../lib/pageLight";
import type { Quote, QuoteSlot, Slot } from "../types";

const WHEN: Record<QuoteSlot, string> = { morning: "Morning", evening: "Evening", both: "Morning and evening" };
const BLANK: QuoteText = { text: "", author: "", slot: "both" };

export default function Quotes() {
  usePageLight();
  const qc = useQueryClient();
  const quotes = useQuery({ queryKey: ["quotes"], queryFn: listQuotes });
  const refresh = () => qc.invalidateQueries({ queryKey: ["quotes"] });
  const [added, setAdded] = useState(0); // remounts the form, which clears it
  const own = quotes.data?.filter((q) => !q.builtin) ?? [];
  const builtin = quotes.data?.filter((q) => q.builtin) ?? [];

  return (
    <main className="page prompts">
      <h1>Quotes</h1>
      <p className="lede">Each check-in opens with one. A quote you add shows that same day, then takes its turn with the rest.</p>
      <div className="add-prompt">
        <QuoteForm key={added} initial={BLANK} submitLabel="Add quote" failed="The quote wasn't added"
          save={(q) => createQuote({ ...q, start_date: todayLocal() })}
          onSaved={() => { setAdded((n) => n + 1); void refresh(); }} />
      </div>
      <section>
        <h2>Your quotes</h2>
        {quotes.isError && <p role="alert" className="error-banner">Couldn't load your quotes. Is the server running?</p>}
        {quotes.data && own.length === 0 && <p className="empty">None yet.</p>}
        <ul className="prompt-list">{own.map((q) => <OwnQuote key={q.id} quote={q} onChanged={refresh} />)}</ul>
      </section>
      {(["morning", "evening"] as Slot[]).map((slot) => {
        const list = builtin.filter((q) => q.slot === slot);
        return (
          <details key={slot} className="builtin">
            <summary>Built-in {slot} quotes ({list.length})</summary>
            <ul className="prompt-list">
              {list.map((q) => <li key={q.id}><p className="prompt-text">{q.text}</p><p className="habit-goal">{credit(q)}</p></li>)}
            </ul>
          </details>
        );
      })}
    </main>
  );
}

function OwnQuote({ quote: q, onChanged }: { quote: Quote; onChanged: () => void }) {
  const [editing, setEditing] = useState(false);
  const toggle = useMutation({ mutationFn: () => patchQuote(q.id, { active: !q.active }), onSuccess: onChanged });
  const remove = useMutation({ mutationFn: () => deleteQuote(q.id), onSuccess: onChanged });
  if (editing) {
    return (
      <li>
        <QuoteForm initial={q} submitLabel="Save" failed="The quote wasn't saved" save={(next) => patchQuote(q.id, next)}
          onSaved={() => { setEditing(false); onChanged(); }} onCancel={() => setEditing(false)} />
      </li>
    );
  }
  return (
    <li className={q.active ? "" : "inactive"}>
      <p className="prompt-text">{q.text}</p>
      <p className="habit-goal">{q.author && `${q.author}. `}{WHEN[q.slot]}{q.active ? "" : ". Paused"}</p>
      <div className="row">
        <button className="quiet" onClick={() => setEditing(true)} aria-label={`Edit ${q.text}`}>Edit</button>
        <button className="quiet" onClick={() => toggle.mutate()}>{q.active ? "Pause" : "Resume"}</button>
        <button className="quiet danger" onClick={() => remove.mutate()} aria-label={`Delete ${q.text}`}>Delete</button>
      </div>
      {(toggle.isError || remove.isError) && <p role="alert" className="error-banner">That change wasn't saved. Try again.</p>}
    </li>
  );
}

function QuoteForm({ initial, submitLabel, failed, save, onSaved, onCancel }: {
  initial: QuoteText; submitLabel: string; failed: string;
  save: (q: QuoteText) => Promise<unknown>; onSaved: () => void; onCancel?: () => void;
}) {
  const id = useId();
  const [text, setText] = useState(initial.text);
  const [author, setAuthor] = useState(initial.author);
  const [slot, setSlot] = useState<QuoteSlot>(initial.slot);
  const mutation = useMutation({ mutationFn: () => save({ text: text.trim(), author: author.trim(), slot }), onSuccess: onSaved });
  const submit = (e: FormEvent) => { e.preventDefault(); if (text.trim()) mutation.mutate(); };
  return (
    <form className="stack" onSubmit={submit}>
      <div className="field">
        <label htmlFor={`${id}-text`}>Quote</label>
        <textarea id={`${id}-text`} rows={2} value={text} onChange={(e) => setText(e.target.value)} />
      </div>
      <div className="field">
        <label htmlFor={`${id}-author`}>Who said it (optional)</label>
        <input id={`${id}-author`} type="text" value={author} onChange={(e) => setAuthor(e.target.value)} />
      </div>
      <div className="row">
        <label htmlFor={`${id}-slot`}>For</label>
        <select id={`${id}-slot`} value={slot} onChange={(e) => setSlot(e.target.value as QuoteSlot)}>
          {(["both", "morning", "evening"] as QuoteSlot[]).map((s) => <option key={s} value={s}>{WHEN[s]}</option>)}
        </select>
        <button type="submit" className="primary" disabled={!text.trim() || mutation.isPending}>{submitLabel}</button>
        {onCancel && <button type="button" className="quiet" onClick={onCancel}>Cancel</button>}
      </div>
      {mutation.isError && <p role="alert" className="error-banner">{failed}: {mutation.error.message}</p>}
    </form>
  );
}
