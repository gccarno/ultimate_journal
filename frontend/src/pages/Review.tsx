import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Link, Navigate, useNavigate, useParams } from "react-router-dom";
import { getReview, saveReviewAnswer, summarizeWeek } from "../api";
import { DictationField } from "../components/DictationField";
import { WeekBars } from "../components/WeekBars";
import { addDays, mondayOf, parseDate, todayLocal, weekToReview } from "../lib/dates";
import { usePageLight } from "../lib/pageLight";
import { useAutosave, type SaveStatus } from "../lib/useAutosave";
import type { Review as Data, ReviewPrompt } from "../types";

const STATUS: Record<SaveStatus, string> = { idle: "", pending: "Saving…", saving: "Saving…", saved: "Saved", error: "Not saved" };
const day = (d: string) => parseDate(d).toLocaleDateString(undefined, { month: "short", day: "numeric" });

export default function Review() {
  usePageLight();
  const { week } = useParams();
  const today = todayLocal();
  const valid = !!week && /^\d{4}-\d{2}-\d{2}$/.test(week) && mondayOf(week) === week && week <= today;
  if (!valid) return <Navigate to={`/review/${weekToReview(today)}`} replace />;
  return <Week key={week} week={week} today={today} />;
}

function Week({ week, today }: { week: string; today: string }) {
  const go = useNavigate();
  const qc = useQueryClient();
  const key = ["review", week];
  const q = useQuery({ queryKey: key, queryFn: () => getReview(week, today) });
  const ask = useMutation({
    mutationFn: () => summarizeWeek(week, today),
    onSuccess: (r) => qc.setQueryData(key, r),
  });
  const next = addDays(week, 7);
  const thisWeek = week === mondayOf(today);
  const d = q.data;

  return (
    <main className="page review">
      <header className="day-head">
        <div className="day-nav">
          <button className="quiet" aria-label="Previous week" onClick={() => go(`/review/${addDays(week, -7)}`)}>‹</button>
          <h1 className="day-title">{day(week)} – {day(addDays(week, 6))}</h1>
          {next <= today && <button className="quiet" aria-label="Next week" onClick={() => go(`/review/${next}`)}>›</button>}
        </div>
        <p className="day-sub">{thisWeek && !d?.finished ? "Your week so far" : "Your week in review"}</p>
      </header>
      {q.isError && <p className="error-banner" role="alert">Couldn't load this week. Is the server running?</p>}
      {/* Start answers only from freshly fetched data, never a cached copy that may be stale. */}
      {d && q.isFetchedAfterMount && (
        <>
          <Habits data={d} />
          <Summary data={d} busy={ask.isPending} error={ask.error?.message} onAsk={() => ask.mutate()} />
          <section aria-labelledby="reflect">
            <h2 id="reflect">Pick what to reflect on</h2>
            <ul className="review-prompts">
              {d.prompts.map((p) => (
                <Prompt key={p.id} week={week} prompt={p}
                  onSaved={() => { // a new summary may have replaced this prompt while it was being answered
                    if (!qc.getQueryData<Data>(key)?.prompts.some((x) => x.id === p.id)) void qc.invalidateQueries({ queryKey: key });
                  }} />
              ))}
            </ul>
          </section>
        </>
      )}
    </main>
  );
}

function Habits({ data }: { data: Data }) {
  return (
    <section aria-labelledby="habits">
      <h2 id="habits">Habits over eight weeks</h2>
      {data.habits.length ? <WeekBars habits={data.habits} finished={data.finished} /> :
        <p className="empty">No habits yet. <Link to="/habits">Add one</Link> to follow it week by week.</p>}
    </section>
  );
}

function Summary({ data, busy, error, onAsk }: { data: Data; busy: boolean; error?: string; onAsk: () => void }) {
  return (
    <section aria-labelledby="summary">
      <h2 id="summary">Summary</h2>
      {data.summary && (
        <div className="review-summary">
          {data.summary.split(/\n+/).map((p, i) => <p key={i}>{p}</p>)}
          {data.habit_comment && <p>{data.habit_comment}</p>}
          {data.summarized_at && (
            <p className="hint">Written by Claude, {new Date(data.summarized_at).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" })}</p>
          )}
        </div>
      )}
      <div className="row">
        <button type="button" className={data.summary ? "" : "primary"} disabled={busy || !data.has_entries} onClick={onAsk}>
          {data.summary ? "Write a new summary" : "Summarize my week with Claude"}
        </button>
        <span className="hint" role="status">
          {busy ? "Reading your week…" : !data.has_entries ? "Nothing is written in this week yet."
            : "Sends this week's journal text to Claude."}
        </span>
      </div>
      {error && !busy && <p className="error-banner" role="alert">{error}</p>}
    </section>
  );
}

function Prompt({ week, prompt, onSaved }: { week: string; prompt: ReviewPrompt; onSaved: () => void }) {
  const [answer, setAnswer] = useState(prompt.answer);
  const [open, setOpen] = useState(prompt.answer !== "");
  const { status, error, schedule, flush } = useAutosave((value: string) =>
    saveReviewAnswer(week, prompt.id, { text: prompt.text, reason: prompt.reason, answer: value }).then(onSaved));
  return (
    <li>
      <label className="review-pick">
        <input type="checkbox" checked={open} disabled={answer !== ""} onChange={(e) => setOpen(e.target.checked)} />
        <span className="prompt-text">{prompt.text}</span>
      </label>
      {prompt.reason && <p className="review-reason">{prompt.reason}</p>}
      {open && (
        <div className="review-answer">
          <DictationField label="Your answer" multiline value={answer}
            onChange={(v) => { setAnswer(v); schedule(v); }} onBlur={() => void flush()} />
          <p className="status" aria-live="polite">{STATUS[status]}{error && <span className="error-banner"> ({error})</span>}</p>
        </div>
      )}
    </li>
  );
}
