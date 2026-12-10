import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { createPrompt, deletePrompt, listPrompts, patchPrompt } from "../api";
import { usePageLight } from "../lib/pageLight";
import type { Prompt, Slot } from "../types";

const TECHNIQUES = ["reframing", "evidence", "decatastrophizing", "gratitude", "values", "behavioral_activation", "self_compassion", "problem_solving"];
const label = (t: string) => t.charAt(0).toUpperCase() + t.slice(1).replace(/_/g, " ");

export default function Prompts() {
  usePageLight();
  const qc = useQueryClient();
  const prompts = useQuery({ queryKey: ["prompts"], queryFn: () => listPrompts() });
  const refresh = () => qc.invalidateQueries({ queryKey: ["prompts"] });
  const toggle = useMutation({ mutationFn: (p: Prompt) => patchPrompt(p.id, { active: !p.active }), onSuccess: refresh });
  const remove = useMutation({ mutationFn: (id: string) => deletePrompt(id), onSuccess: refresh });
  const custom = prompts.data?.filter((p) => !p.builtin) ?? [];
  const builtin = prompts.data?.filter((p) => p.builtin) ?? [];

  return (
    <main className="page prompts">
      <h1>Prompts</h1>
      <p className="lede">Each check-in shows the prompt you've gone longest without. Your own prompts join the rotation.</p>
      <AddPrompt onAdded={refresh} />
      <section>
        <h2>Your prompts</h2>
        {custom.length === 0 ? <p className="empty">None yet.</p> : (
          <ul className="prompt-list">
            {custom.map((p) => (
              <li key={p.id} className={p.active ? "" : "inactive"}>
                <p className="prompt-text">{p.text}</p>
                <p className="habit-goal">{label(p.slot)}, {label(p.technique).toLowerCase()}{p.active ? "" : ". Paused"}</p>
                <div className="row">
                  <button className="quiet" onClick={() => toggle.mutate(p)}>{p.active ? "Pause" : "Resume"}</button>
                  <button className="quiet danger" onClick={() => remove.mutate(p.id)}>Delete</button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </section>
      {(["morning", "evening"] as Slot[]).map((slot) => (
        <details key={slot} className="builtin">
          <summary>Built-in {slot} prompts ({builtin.filter((p) => p.slot === slot).length})</summary>
          <ul className="prompt-list">
            {builtin.filter((p) => p.slot === slot).map((p) => (
              <li key={p.id}><p className="prompt-text">{p.text}</p><p className="habit-goal">{label(p.technique)}</p></li>
            ))}
          </ul>
        </details>
      ))}
    </main>
  );
}

function AddPrompt({ onAdded }: { onAdded: () => void }) {
  const [text, setText] = useState("");
  const [slot, setSlot] = useState<Slot>("evening");
  const [technique, setTechnique] = useState("reframing");
  const add = useMutation({
    mutationFn: () => createPrompt({ text: text.trim(), slot, technique }),
    onSuccess: () => { setText(""); onAdded(); },
  });
  const submit = (e: FormEvent) => { e.preventDefault(); if (text.trim()) add.mutate(); };
  return (
    <form className="add-prompt stack" onSubmit={submit}>
      <div className="field">
        <label htmlFor="p-text">New prompt</label>
        <textarea id="p-text" rows={2} value={text} onChange={(e) => setText(e.target.value)}
          placeholder="What's one thing I'm avoiding, and what's the smallest step toward it?" />
      </div>
      <div className="row">
        <label htmlFor="p-slot">For</label>
        <select id="p-slot" value={slot} onChange={(e) => setSlot(e.target.value as Slot)}>
          <option value="morning">Morning</option><option value="evening">Evening</option>
        </select>
        <label htmlFor="p-tech">Technique</label>
        <select id="p-tech" value={technique} onChange={(e) => setTechnique(e.target.value)}>
          {TECHNIQUES.map((t) => <option key={t} value={t}>{label(t)}</option>)}
        </select>
        <button type="submit" className="primary" disabled={!text.trim() || add.isPending}>Add prompt</button>
      </div>
      {add.isError && <p role="alert" className="error-banner">The prompt wasn't added: {add.error.message}</p>}
    </form>
  );
}
