import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type ReactNode } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { createThought, getThought, listDistortions, updateThought } from "../api";
import { DictationField } from "../components/DictationField";
import { DistortionPicker } from "../components/DistortionPicker";
import { longDate, todayLocal } from "../lib/dates";
import { usePageLight } from "../lib/pageLight";
import { useAutosave } from "../lib/useAutosave";
import type { Emotion, ThoughtIn, ThoughtRecord as TR } from "../types";

export default function ThoughtRecord() {
  usePageLight();
  const { id } = useParams();
  const existing = useQuery({ queryKey: ["thought", id], queryFn: () => getThought(id!), enabled: !!id });
  // Start the form only from data fetched now: a cached copy may predate the last autosave.
  if (id && !(existing.data && existing.isFetchedAfterMount)) {
    return <main className="page">{existing.isError ? <p role="alert">That thought record wasn't found.</p> : null}</main>;
  }
  return <Form key={id ?? "new"} record={existing.data ?? null} />;
}

function Step({ n, title, hint, children }: { n: number; title: string; hint?: string; children: ReactNode }) {
  return (
    <section className="step" aria-labelledby={`step-${n}`}>
      <span className="step-n" aria-hidden="true">{n}</span>
      <div className="step-body">
        <h2 id={`step-${n}`}>{title}</h2>
        {hint && <p className="field-hint">{hint}</p>}
        {children}
      </div>
    </section>
  );
}

function Form({ record }: { record: TR | null }) {
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const distortions = useQuery({ queryKey: ["distortions"], queryFn: listDistortions, staleTime: Infinity });
  const [t, setT] = useState<ThoughtIn>(() => record ? strip(record) : {
    date: params.get("date") ?? todayLocal(),
    entry_id: params.get("entry"),
    situation: "", automatic_thought: "", emotions: [], distortions: [],
    evidence_for: "", evidence_against: "", balanced_thought: "",
  });
  const [newEmotion, setNewEmotion] = useState("");

  const create = useMutation({ mutationFn: (v: ThoughtIn) => createThought(v), onSuccess: (r) => navigate(`/thought/${r.id}`, { replace: true }) });
  const qc = useQueryClient();
  const autosave = useAutosave((v: ThoughtIn) =>
    updateThought(record!.id, v).then((saved) => qc.setQueryData(["thought", saved.id], saved)));

  const update = (patch: Partial<ThoughtIn>) => {
    const next = { ...t, ...patch };
    setT(next);
    if (record && next.automatic_thought.trim()) autosave.schedule(next);
  };
  const text = (key: "situation" | "automatic_thought" | "evidence_for" | "evidence_against" | "balanced_thought") => ({
    value: t[key],
    onChange: (v: string) => update({ [key]: v }),
    onBlur: () => void (record && autosave.flush()),
  });
  const setEmotion = (i: number, patch: Partial<Emotion>) =>
    update({ emotions: t.emotions.map((e, j) => (j === i ? { ...e, ...patch } : e)) });
  const addEmotion = () => {
    const name = newEmotion.trim();
    if (!name) return;
    update({ emotions: [...t.emotions, { name, before: 50, after: null }] });
    setNewEmotion("");
  };

  return (
    <main className="page thought">
      <h1>Thought record</h1>
      <p className="lede">
        {longDate(t.date)}. Slow down one upsetting moment and look at it from a few angles.
        {t.entry_id && <> From your <Link to={`/?date=${t.date}&slot=evening`}>evening check-in</Link>.</>}
      </p>

      <Step n={1} title="What happened?" hint="Just the facts: where you were, who was there, what happened.">
        <DictationField label="Situation" multiline {...text("situation")} />
      </Step>
      <Step n={2} title="What went through your mind?" hint="The thought that showed up, in the words it used.">
        <DictationField label="Automatic thought" multiline {...text("automatic_thought")} />
      </Step>
      <Step n={3} title="How did it make you feel?" hint="Name each emotion and rate how strong it was, 0 to 100.">
        <ul className="emotions">
          {t.emotions.map((e, i) => (
            <li key={i}>
              <Slider label={`${e.name}, before`} name={e.name} value={e.before} onChange={(before) => setEmotion(i, { before })} />
              <button type="button" className="quiet" onClick={() => update({ emotions: t.emotions.filter((_, j) => j !== i) })}
                aria-label={`Remove ${e.name}`}>Remove</button>
            </li>
          ))}
        </ul>
        <div className="row">
          <label className="sr-only" htmlFor="new-emotion">Emotion</label>
          <input id="new-emotion" type="text" placeholder="anxious, sad, angry…" value={newEmotion}
            onChange={(e) => setNewEmotion(e.target.value)}
            onKeyDown={(e) => { if (e.key === "Enter") { e.preventDefault(); addEmotion(); } }} />
          <button type="button" onClick={addEmotion} aria-label="Add emotion">Add</button>
        </div>
      </Step>
      <Step n={4} title="Which thinking traps fit?" hint="Pick any that apply. It's fine if none do.">
        {distortions.data && (
          <DistortionPicker distortions={distortions.data} selected={t.distortions} onChange={(d) => update({ distortions: d })} />
        )}
      </Step>
      <Step n={5} title="What's the evidence?" hint="Look at it like a fair-minded friend would.">
        <div className="stack">
          <DictationField label="Evidence for the thought" multiline {...text("evidence_for")} />
          <DictationField label="Evidence against the thought" multiline {...text("evidence_against")} />
        </div>
      </Step>
      <Step n={6} title="What's a more balanced thought?" hint="Something true that takes all the evidence into account.">
        <DictationField label="Balanced thought" multiline {...text("balanced_thought")} />
      </Step>
      <Step n={7} title="How do you feel now?" hint="Re-rate each emotion.">
        {t.emotions.length === 0 ? <p className="empty">Add an emotion in step 3 to re-rate it here.</p> : (
          <ul className="emotions">
            {t.emotions.map((e, i) => (
              <li key={i}>
                <Slider label={`${e.name}, after`} name={e.name} value={e.after} placeholder={e.before}
                  onChange={(after) => setEmotion(i, { after })} />
                <span className="shift">{e.after == null ? "not re-rated" : `${e.before} → ${e.after}`}</span>
              </li>
            ))}
          </ul>
        )}
      </Step>

      <footer className="thought-foot">
        {record ? (
          <p className="status" aria-live="polite">{autosave.status === "saved" ? "Saved" : autosave.status === "error" ? "Not saved" : autosave.status === "idle" ? "" : "Saving…"}</p>
        ) : (
          <>
            <button className="primary" disabled={!t.automatic_thought.trim() || create.isPending} onClick={() => create.mutate(t)}>
              Save thought record
            </button>
            {!t.automatic_thought.trim() && <span className="field-hint">Write the automatic thought (step 2) to save.</span>}
            {create.isError && <p role="alert" className="error-banner">It wasn't saved: {String(create.error.message)}</p>}
          </>
        )}
      </footer>
    </main>
  );
}

function Slider({ label, name, value, placeholder, onChange }: {
  label: string; name: string; value: number | null; placeholder?: number; onChange: (v: number) => void;
}) {
  const id = `slider-${label.replace(/\W+/g, "-")}`;
  const shown = value ?? placeholder ?? 50;
  return (
    <div className={`slider${value == null ? " unset" : ""}`}>
      <label htmlFor={id}>{name}</label>
      <input id={id} type="range" min={0} max={100} step={5} value={shown} aria-label={label}
        onChange={(e) => onChange(Number(e.target.value))} />
      <output htmlFor={id}>{value ?? "–"}</output>
    </div>
  );
}

function strip(r: TR): ThoughtIn {
  const { id: _id, created_at: _c, updated_at: _u, ...rest } = r;
  return rest;
}
