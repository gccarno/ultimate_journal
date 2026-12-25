import type { Worksheet, WorksheetTemplate } from "../types";

/** What a saved worksheet is called in a list: its name, and the answer that says what it's about. */
export function worksheetTitle(w: Worksheet, templates: WorksheetTemplate[]) {
  const template = templates.find((t) => t.id === w.template_id);
  const subject = template && w.answers[template.title_field];
  return { name: template?.name ?? "Unknown worksheet", subject: typeof subject === "string" ? subject : "" };
}
