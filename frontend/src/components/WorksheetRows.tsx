import { rowName, rowsOf } from "../lib/worksheets";
import type { Answers, Row, RowsField } from "../types";
import { DictationField } from "./DictationField";
import { Slider } from "./Slider";

interface Props { field: RowsField; answers: Answers; onChange: (rows: Row[]) => void; onBlur: () => void }

const rating = (v: unknown) => (typeof v === "number" ? v : null);
const replace = (rows: Row[], i: number, id: string, value: unknown) => rows.map((r, j) => (j === i ? { ...r, [id]: value } : r));

/** The list itself: add, fill in and remove rows. An empty list shows one row to start in. */
export function RowsInput({ field, answers, onChange, onBlur }: Props) {
  const saved = rowsOf(answers, field);
  const rows = saved.length ? saved : [{}];
  return (
    <div className="stack">
      {rows.map((row, i) => (
        <fieldset key={i} className="sheet-row" aria-label={rowName(row, field) || `Row ${i + 1}`}>
          {field.columns.map((c) => c.kind === "text" ? (
            <DictationField key={c.id} label={c.label} value={typeof row[c.id] === "string" ? row[c.id] as string : ""}
              onChange={(v) => onChange(replace(rows, i, c.id, v))} onBlur={onBlur} />
          ) : (
            <Slider key={c.id} label={`${c.label}, row ${i + 1}`} name={c.label} value={rating(row[c.id])}
              onChange={(v) => onChange(replace(rows, i, c.id, v))} />
          ))}
          {saved.length > 0 && (
            <button type="button" className="quiet" aria-label={`Remove ${rowName(row, field) || `row ${i + 1}`}`}
              onClick={() => onChange(rows.filter((_, j) => j !== i))}>Remove</button>
          )}
        </fieldset>
      ))}
      <div><button type="button" onClick={() => onChange([...rows, {}])}>{field.add}</button></div>
    </div>
  );
}

/** The step you come back to: each named row's `later` ratings, next to what was expected. */
export function RowsLater({ field, answers, onChange }: Omit<Props, "onBlur">) {
  const rows = rowsOf(answers, field);
  if (!rows.some((r) => rowName(r, field))) return <p className="empty">Fill in the step above first.</p>;
  return (
    <ul className="later">
      {rows.map((row, i) => rowName(row, field) && (
        <li key={i}>
          <strong>{rowName(row, field)}</strong>
          <span className="shift">
            {field.columns.filter((c) => c.kind === "rating" && row[c.id] != null).map((c) => `${c.label}: ${row[c.id]}`).join(", ")}
          </span>
          {field.later!.columns.map((c) => (
            <Slider key={c.id} label={`${c.label}, row ${i + 1}`} name={c.label} value={rating(row[c.id])}
              onChange={(v) => onChange(replace(rows, i, c.id, v))} />
          ))}
        </li>
      ))}
    </ul>
  );
}
