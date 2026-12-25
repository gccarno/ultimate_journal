import type { Answers, Row, RowsField, Worksheet, WorksheetTemplate } from "../types";

/** The rows of a `rows` answer. */
export const rowsOf = (answers: Answers, field: RowsField): Row[] => {
  const v = answers[field.id];
  return Array.isArray(v) ? v : [];
};

export const rowName = (row: Row, field: RowsField): string => {
  const v = row[field.columns[0].id];
  return typeof v === "string" ? v.trim() : "";
};

const isBlank = (row: Row) => Object.values(row).every((v) => v == null || (typeof v === "string" && !v.trim()));

/** Answers as saved: rows that were added but never filled in are left out. */
export function withoutBlankRows(answers: Answers, template: WorksheetTemplate): Answers {
  const out = { ...answers };
  for (const f of template.fields) {
    if (f.kind === "rows" && f.id in out) out[f.id] = rowsOf(out, f).filter((r) => !isBlank(r));
  }
  return out;
}

/** How many named rows still wait for their `later` ratings. */
export const leftToRate = (answers: Answers, template: WorksheetTemplate): number =>
  template.fields.reduce((n, f) => n + (f.kind === "rows" && f.later
    ? rowsOf(answers, f).filter((r) => rowName(r, f) && f.later!.columns.some((c) => r[c.id] == null)).length
    : 0), 0);

/** What a saved worksheet is called in a list: its name, and the answer that says what it's about. */
export function worksheetTitle(w: Worksheet, templates: WorksheetTemplate[]) {
  const template = templates.find((t) => t.id === w.template_id);
  const subject = template && w.answers[template.title_field];
  return {
    name: template?.name ?? "Unknown worksheet",
    subject: typeof subject === "string" ? subject : "",
    left: template ? leftToRate(w.answers, template) : 0,
  };
}
