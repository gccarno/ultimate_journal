import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { createHabit, deleteHabit, habitGrid, listHabits, patchHabit } from "../api";
import { goalText } from "../components/HabitCheck";
import { habitColor, habitStyle, SWATCHES } from "../lib/habitColor";
import { addDays, todayLocal } from "../lib/dates";
import { usePageLight } from "../lib/pageLight";
import type { HabitIn, HabitView } from "../types";

export default function Habits() {
  usePageLight();
  const qc = useQueryClient();
  const today = todayLocal();
  const [showArchived, setShowArchived] = useState(false);
  const [editing, setEditing] = useState<HabitView | null>(null);
  const habits = useQuery({ queryKey: ["habits", today, showArchived], queryFn: () => listHabits(today, showArchived) });
  const refresh = () => qc.invalidateQueries({ queryKey: ["habits"] });
  const archive = useMutation({
    mutationFn: ({ id, archived }: { id: string; archived: boolean }) => patchHabit(id, { archived }),
    onSuccess: refresh,
  });
  const remove = useMutation({ mutationFn: (id: string) => deleteHabit(id), onSuccess: refresh });

  return (
    <main className="page habits">
      <h1>Habits</h1>
      <p className="lede">Check these off in your evening check-in. Archiving a habit keeps its history.</p>
      {habits.data?.length === 0 && <p className="empty">No habits yet. Add your first one below.</p>}
      {(["good", "bad"] as const).map((polarity) => {
        const rows = habits.data?.filter((h) => h.polarity === polarity) ?? [];
        if (!rows.length) return null;
        return (
          <section key={polarity} className="habit-group">
            <h2 className="group-title">{polarity === "good" ? "Good habits" : "Bad habits"}</h2>
            <ul className="habit-rows">
              {rows.map((h) => (
                <HabitRow key={h.id} habit={h} today={today}
                  onEdit={() => setEditing(h)}
                  onArchive={() => archive.mutate({ id: h.id, archived: !h.archived })}
                  onDelete={() => remove.mutate(h.id)} />
              ))}
            </ul>
          </section>
        );
      })}
      <label className="row toggle">
        <input type="checkbox" checked={showArchived} onChange={(e) => setShowArchived(e.target.checked)} />
        Show archived habits
      </label>
      <HabitForm key={editing?.id ?? "new"} editing={editing} today={today}
        onDone={() => { setEditing(null); void refresh(); }} />
    </main>
  );
}

function HabitRow({ habit: h, today, onEdit, onArchive, onDelete }: {
  habit: HabitView; today: string; onEdit: () => void; onArchive: () => void; onDelete: () => void;
}) {
  const [confirming, setConfirming] = useState(false);
  const start = addDays(today, -34);
  const grid = useQuery({ queryKey: ["grid", h.id, start, today], queryFn: () => habitGrid(h.id, start, today) });
  const bad = h.polarity === "bad";
  const unit = (n: number) => h.frequency === "weekly" ? (n === 1 ? "week" : "weeks") : (n === 1 ? "day" : "days");
  return (
    <li className={`habit-row${h.archived ? " archived" : ""}${bad ? " bad" : ""}`} style={habitStyle(h)}>
      <div className="habit-row-head">
        <div>
          <h2>{h.name}{h.archived && <span className="tag">Archived</span>}</h2>
          <p className="habit-goal">{goalText(h)}</p>
        </div>
        <dl className="habit-stats">
          {!h.has_goal ? (
            <div><dt>Last 7 days</dt><dd>{h.total_7d}{h.unit ? ` ${h.unit}` : ""}</dd></div>
          ) : bad ? <>
            <div><dt>Clean</dt><dd>{h.streak ?? 0} {unit(h.streak ?? 0)}</dd></div>
            <div><dt>Slips this week</dt><dd>{h.week[0]}{h.frequency === "weekly" ? ` of ${h.week[1]} allowed` : ""}</dd></div>
          </> : <>
            <div><dt>Streak</dt><dd>{h.streak ?? 0} {unit(h.streak ?? 0)}</dd></div>
            <div><dt>This week</dt><dd>{h.week[0]} of {h.week[1]}</dd></div>
          </>}
        </dl>
      </div>
      {grid.data && (
        <div className="grid" role="img" aria-label={bad
          ? `Last 5 weeks of ${h.name}: ${grid.data.filter((c) => !c.before_start && h.has_goal && !c.met).length} slip days`
          : `Last 5 weeks of ${h.name}: ${grid.data.filter((c) => c.met).length} days met`}>
          {grid.data.map((c) => (
            <span key={c.date} className={`cell${c.before_start ? " before"
              : bad ? (h.has_goal && !c.met ? " slip" : "")
              : c.met ? " met" : c.value ? " part" : ""}`}
              title={`${c.date}${c.value != null ? `: ${c.value}` : ""}`} />
          ))}
        </div>
      )}
      <div className="row habit-actions">
        <button className="quiet" onClick={onEdit} aria-label={`Edit ${h.name}`}>Edit</button>
        <button className="quiet" onClick={onArchive} aria-label={`${h.archived ? "Unarchive" : "Archive"} ${h.name}`}>
          {h.archived ? "Unarchive" : "Archive"}
        </button>
        {confirming ? (
          <span className="row confirm">
            Delete {h.name} and its history?
            <button className="danger" onClick={onDelete}>Delete</button>
            <button className="quiet" onClick={() => setConfirming(false)}>Keep it</button>
          </span>
        ) : (
          <button className="quiet danger" onClick={() => setConfirming(true)} aria-label={`Delete ${h.name}`}>Delete</button>
        )}
      </div>
    </li>
  );
}

function HabitForm({ editing, today, onDone }: { editing: HabitView | null; today: string; onDone: () => void }) {
  const [name, setName] = useState(editing?.name ?? "");
  const [kind, setKind] = useState<HabitIn["kind"]>(editing?.kind ?? "boolean");
  const [target, setTarget] = useState(editing?.target != null ? String(editing.target) : "");
  const [unit, setUnit] = useState(editing?.unit ?? "");
  const [frequency, setFrequency] = useState<HabitIn["frequency"]>(editing?.frequency ?? "daily");
  const [perWeek, setPerWeek] = useState(String(editing?.per_week ?? 3));
  const [polarity, setPolarity] = useState<HabitIn["polarity"]>(editing?.polarity ?? "good");
  const [color, setColor] = useState<string | null>(editing?.color ?? null);
  const bad = polarity === "bad";
  const perWeekOptions = bad ? [0, 1, 2, 3, 4, 5, 6] : [1, 2, 3, 4, 5, 6, 7];
  const perWeekValue = perWeekOptions.includes(Number(perWeek)) ? perWeek : String(bad ? 1 : 3);
  const save = useMutation({
    mutationFn: () => {
      const body = {
        name: name.trim(),
        ...(kind === "numeric" ? { target: target.trim() === "" ? null : Number(target), unit: unit.trim() || null } : {}),
        frequency,
        ...(frequency === "weekly" ? { per_week: Number(perWeekValue) } : {}),
        polarity,
        color,
      };
      return editing ? patchHabit(editing.id, body) : createHabit({ ...body, kind, start_date: today } as HabitIn);
    },
    onSuccess: () => {
      if (!editing) { setName(""); setTarget(""); setUnit(""); }
      onDone();
    },
  });
  const targetOk = target.trim() === "" || (Number.isFinite(Number(target)) && (bad ? Number(target) >= 0 : Number(target) > 0));
  const valid = name.trim() && (kind === "boolean" || targetOk);
  const submit = (e: FormEvent) => { e.preventDefault(); if (valid) save.mutate(); };

  return (
    <form className="habit-form" onSubmit={submit}>
      <h2>{editing ? `Edit ${editing.name}` : "Add a habit"}</h2>
      <div className="form-grid">
        <label htmlFor="h-name">Name</label>
        <input id="h-name" type="text" value={name} onChange={(e) => setName(e.target.value)} placeholder="Meditate, Read, Walk…" />

        <span id="h-pol">This habit is</span>
        <div className="row" role="radiogroup" aria-labelledby="h-pol">
          <label className="row"><input type="radio" name="polarity" checked={!bad}
            onChange={() => setPolarity("good")} />Good (build it)</label>
          <label className="row"><input type="radio" name="polarity" checked={bad}
            onChange={() => setPolarity("bad")} />Bad (break it)</label>
        </div>

        <span id="h-kind">Track it as</span>
        <div className="row" role="radiogroup" aria-labelledby="h-kind">
          <label className="row"><input type="radio" name="kind" checked={kind === "boolean"} disabled={!!editing}
            onChange={() => setKind("boolean")} />{bad ? "Slipped or not" : "Done or not done"}</label>
          <label className="row"><input type="radio" name="kind" checked={kind === "numeric"} disabled={!!editing}
            onChange={() => setKind("numeric")} />An amount</label>
        </div>

        {kind === "numeric" && <>
          <label htmlFor="h-target">{bad ? "Limit" : "Target"}</label>
          <div>
            <div className="row">
              <input id="h-target" type="number" min={0} step="any" value={target} onChange={(e) => setTarget(e.target.value)}
                aria-describedby="h-target-hint" />
              <label htmlFor="h-unit" className="sr-only">Unit</label>
              <input id="h-unit" type="text" value={unit} onChange={(e) => setUnit(e.target.value)} placeholder="pages, minutes, glasses…" />
            </div>
            <p id="h-target-hint" className="hint">Leave empty to just track</p>
          </div>
        </>}

        <label htmlFor="h-freq">How often</label>
        <select id="h-freq" value={frequency} onChange={(e) => setFrequency(e.target.value as HabitIn["frequency"])}>
          <option value="daily">Every day</option>
          <option value="weekly">Some days each week</option>
        </select>

        {frequency === "weekly" && <>
          <label htmlFor="h-per">{bad ? "At most N slip days a week" : "Times per week"}</label>
          <select id="h-per" value={perWeekValue} onChange={(e) => setPerWeek(e.target.value)}>
            {perWeekOptions.map((n) => <option key={n} value={n}>{n}</option>)}
          </select>
        </>}

        <span id="h-color">Color</span>
        <div className="row swatches" role="group" aria-labelledby="h-color">
          {SWATCHES.map((sw) => (
            <button key={sw} type="button" className="color-swatch" aria-label={sw} title={sw}
              aria-pressed={habitColor({ polarity, color }) === sw && color !== null}
              style={{ "--habit": `var(--habit-${sw})` } as React.CSSProperties}
              onClick={() => setColor(sw)} />
          ))}
          <button type="button" className="quiet" aria-pressed={color === null} onClick={() => setColor(null)}>Default</button>
        </div>
      </div>
      <div className="row">
        <button type="submit" className="primary" disabled={!valid || save.isPending}>{editing ? "Save habit" : "Add habit"}</button>
        {editing && <button type="button" className="quiet" onClick={onDone}>Cancel</button>}
      </div>
      {save.isError && <p role="alert" className="error-banner">The habit wasn't saved: {save.error.message}</p>}
    </form>
  );
}
