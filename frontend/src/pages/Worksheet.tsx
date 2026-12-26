import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { createWorksheet, deleteWorksheet, getWorksheet, listWorksheetTemplates, updateWorksheet } from "../api";
import { DictationField } from "../components/DictationField";
import { Step } from "../components/Step";
import { RowsInput, RowsLater } from "../components/WorksheetRows";
import { longDate, todayLocal } from "../lib/dates";
import { usePageLight } from "../lib/pageLight";
import { useAutosave } from "../lib/useAutosave";
import { withoutBlankRows } from "../lib/worksheets";
import type { Answers, RowsField, Worksheet as Saved, WorksheetField, WorksheetTemplate } from "../types";

/** /worksheets/new/:templateId starts one, /worksheets/:id opens a saved one. */
export default function Worksheet() {
  usePageLight();
  const { id, templateId } = useParams();
  const templates = useQuery({ queryKey: ["worksheet-templates"], queryFn: listWorksheetTemplates, staleTime: Infinity });
  const existing = useQuery({ queryKey: ["worksheet", id], queryFn: () => getWorksheet(id!), enabled: !!id });

  if (templates.isError || existing.isError) {
    return <main className="page"><p role="alert">That worksheet couldn't be opened.</p></main>;
  }
  // Start the form only from data fetched now: a cached copy may predate the last autosave.
  if (!templates.data || (id && !(existing.data && existing.isFetchedAfterMount))) return <main className="page" />;

  const saved = existing.data ?? null;
  const template = templates.data.find((t) => t.id === (saved?.template_id ?? templateId));
  if (template) return <Form key={id ?? "new"} template={template} saved={saved} />;
  return saved ? <ReadOnly saved={saved} /> : <main className="page"><p role="alert">There's no worksheet with that name.</p></main>;
}

function Form({ template, saved }: { template: WorksheetTemplate; saved: Saved | null }) {
  const navigate = useNavigate();
  const qc = useQueryClient();
  const known = new Set(template.fields.map((f) => f.id));
  const [answers, setAnswers] = useState<Answers>(
    () => Object.fromEntries(Object.entries(saved?.answers ?? {}).filter(([k]) => known.has(k))));
  const [params] = useSearchParams();
  const [date] = useState(() => saved?.date ?? params.get("date") ?? todayLocal());
  const [entryId] = useState(() => (saved ? saved.entry_id : params.get("entry")));
  const slot = entryId?.split("_")[1];
  const [confirming, setConfirming] = useState(false);

  const refreshLists = () => qc.invalidateQueries({ queryKey: ["worksheets"] });
  const create = useMutation({
    mutationFn: () => createWorksheet({ template_id: template.id, date, entry_id: entryId, answers: withoutBlankRows(answers, template) }),
    onSuccess: (w) => { void refreshLists(); navigate(`/worksheets/${w.id}`, { replace: true }); },
  });
  const autosave = useAutosave((v: Answers) => updateWorksheet(saved!.id, withoutBlankRows(v, template)).then((w) => {
    qc.setQueryData(["worksheet", w.id], w);
    void refreshLists();
  }));
  const remove = useMutation({
    mutationFn: async () => { await autosave.flush(); await deleteWorksheet(saved!.id); },
    onSuccess: () => { void refreshLists(); navigate("/worksheets", { replace: true }); },
  });

  const subject = answers[template.title_field];
  const ready = typeof subject === "string" && !!subject.trim();
  // A list with ratings to fill in later is asked in two steps.
  const steps = template.fields.flatMap((f) => f.kind === "rows" && f.later
    ? [{ field: f, later: false, label: f.label, hint: f.hint }, { field: f, later: true, label: f.later.label, hint: f.later.hint }]
    : [{ field: f, later: false, label: f.label, hint: f.hint }]);
  const titleStep = steps.findIndex((s) => s.field.id === template.title_field) + 1;
  const set = (id: string, value: unknown) => {
    const next = { ...answers, [id]: value };
    setAnswers(next);
    const title = next[template.title_field];
    if (saved && typeof title === "string" && title.trim()) autosave.schedule(next);
  };

  const flush = () => void (saved && autosave.flush());

  return (
    <main className="page thought">
      <h1>{template.name}</h1>
      <p className="lede">
        {longDate(date)}. {template.when}
        {slot && <> From your <Link to={`/?date=${date}&slot=${slot}`}>{slot} check-in</Link>.</>}
      </p>

      {steps.map(({ field: f, later, label, hint }, i) => (
        <Step key={label} n={i + 1} title={label} hint={hint}>
          {f.kind === "rows" ? (later
            ? <RowsLater field={f} answers={answers} onChange={(v) => set(f.id, v)} />
            : <RowsInput field={f} answers={answers} onChange={(v) => set(f.id, v)} onBlur={flush} />
          ) : <FieldInput field={f} value={answers[f.id]} onChange={(v) => set(f.id, v)} onBlur={flush} />}
        </Step>
      ))}

      <footer className="thought-foot">
        {saved ? (
          <>
            <p className="status" aria-live="polite">
              {!ready ? `Fill in step ${titleStep} to save your changes.` : STATUS[autosave.status]}
            </p>
            {confirming ? (
              <>
                <span>Delete this worksheet?</span>
                <button type="button" disabled={remove.isPending} onClick={() => remove.mutate()}>Yes, delete</button>
                <button type="button" className="quiet" onClick={() => setConfirming(false)}>Keep it</button>
              </>
            ) : <button type="button" className="quiet" onClick={() => setConfirming(true)}>Delete</button>}
            {remove.isError && <p role="alert" className="error-banner">It wasn't deleted: {String(remove.error.message)}</p>}
          </>
        ) : (
          <>
            <button className="primary" disabled={!ready || create.isPending} onClick={() => create.mutate()}>Save worksheet</button>
            {!ready && <span className="field-hint">Fill in step {titleStep} to save.</span>}
            {create.isError && <p role="alert" className="error-banner">It wasn't saved: {String(create.error.message)}</p>}
          </>
        )}
      </footer>
    </main>
  );
}

const STATUS = { idle: "", pending: "Saving…", saving: "Saving…", saved: "Saved", error: "Not saved" };

function FieldInput({ field, value, onChange, onBlur }: {
  field: Exclude<WorksheetField, RowsField>; value: unknown; onChange: (v: unknown) => void; onBlur: () => void;
}) {
  switch (field.kind) {
    case "text":
      return <DictationField label="Your answer" multiline value={typeof value === "string" ? value : ""} onChange={onChange} onBlur={onBlur} />;
    case "split":
      return <Split field={field} value={typeof value === "number" ? value : null} onChange={onChange} />;
  }
}

function Split({ field, value, onChange }: {
  field: Extract<WorksheetField, { kind: "split" }>; value: number | null; onChange: (v: number) => void;
}) {
  const shown = value ?? 50;
  return (
    <div className={`split${value == null ? " unset" : ""}`}>
      <span>{field.left} <output>{value ?? "–"}</output></span>
      {/* A click that leaves the thumb at 50 fires no change event, but it is still an answer. */}
      <input type="range" min={0} max={100} step={5} value={shown} aria-label={field.label}
        aria-valuetext={value == null ? "Not set" : `${field.left} ${value}, ${field.right} ${100 - value}`}
        onChange={(e) => onChange(Number(e.target.value))}
        onClick={(e) => { if (value == null) onChange(Number(e.currentTarget.value)); }} />
      <span>{field.right} <output>{value == null ? "–" : 100 - value}</output></span>
    </div>
  );
}

/** A worksheet saved by a newer version of the app. */
function ReadOnly({ saved }: { saved: Saved }) {
  return (
    <main className="page thought">
      <h1>Unknown worksheet</h1>
      <p className="lede">{longDate(saved.date)}. This was made in a newer version of the app, so you can read it here but not change it.</p>
      <dl>
        {Object.entries(saved.answers).map(([k, v]) => (
          <div key={k}><dt>{k.replace(/_/g, " ")}</dt><dd className="answer">{typeof v === "string" ? v : JSON.stringify(v)}</dd></div>
        ))}
      </dl>
    </main>
  );
}
