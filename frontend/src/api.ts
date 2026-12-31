import type {
  Answers, Checkin, CloudStatus, Day, Distortion, Entry, EntryIn, GridCell, HabitIn, HabitView, Insights, Prompt, Quote, QuoteSlot, Review, Slot,
  SyncResult, ThoughtIn, ThoughtRecord, Worksheet, WorksheetTemplate,
} from "./types";

export class ApiError extends Error {
  constructor(public status: number, public detail: string) {
    super(detail);
  }
}

async function req<T>(method: string, path: string, body?: unknown): Promise<T> {
  const res = await fetch(path, {
    method,
    headers: body === undefined ? undefined : { "Content-Type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (!res.ok) {
    let detail = res.statusText;
    try {
      const j = await res.json();
      detail = typeof j.detail === "string" ? j.detail : JSON.stringify(j.detail);
    } catch { /* not json */ }
    throw new ApiError(res.status, detail);
  }
  if (res.status === 204) return undefined as T;
  const type = res.headers.get("content-type") ?? "";
  return (type.includes("json") ? res.json() : res.text()) as Promise<T>;
}

const q = (params: Record<string, string | boolean | undefined>) =>
  new URLSearchParams(Object.entries(params).filter(([, v]) => v !== undefined).map(([k, v]) => [k, String(v)])).toString();

// Days & entries
export const getDay = (date: string) => req<Day>("GET", `/api/days/${date}`);
export const saveEntry = (date: string, slot: Slot, body: EntryIn) => req<Entry>("PUT", `/api/entries/${date}/${slot}`, body);
export const deleteEntry = (date: string, slot: Slot) => req<void>("DELETE", `/api/entries/${date}/${slot}`);
export const listEntries = (start: string, end: string) => req<Entry[]>("GET", `/api/entries?${q({ start, end })}`);

// Prompts
export const listPrompts = (slot?: Slot) => req<Prompt[]>("GET", `/api/prompts?${q({ slot })}`);
export const createPrompt = (body: { text: string; slot: Slot; technique: string }) => req<Prompt>("POST", "/api/prompts", body);
export const patchPrompt = (id: string, body: { text?: string; active?: boolean }) => req<Prompt>("PATCH", `/api/prompts/${id}`, body);
export const deletePrompt = (id: string) => req<void>("DELETE", `/api/prompts/${id}`);

// Quotes
export interface QuoteText { text: string; author: string; slot: QuoteSlot }
export const listQuotes = () => req<Quote[]>("GET", "/api/quotes");
export const createQuote = (body: QuoteText & { start_date: string }) => req<Quote>("POST", "/api/quotes", body);
export const patchQuote = (id: string, body: Partial<QuoteText> & { active?: boolean }) => req<Quote>("PATCH", `/api/quotes/${id}`, body);
export const deleteQuote = (id: string) => req<void>("DELETE", `/api/quotes/${id}`);

// Habits
export const listHabits = (date: string, includeArchived = false) =>
  req<HabitView[]>("GET", `/api/habits?${q({ date, include_archived: includeArchived || undefined })}`);
export const createHabit = (body: HabitIn) => req<HabitView>("POST", "/api/habits", body);
export const patchHabit = (id: string, body: Partial<HabitIn> & { archived?: boolean }) => req<HabitView>("PATCH", `/api/habits/${id}`, body);
export const deleteHabit = (id: string) => req<void>("DELETE", `/api/habits/${id}`);
export const checkin = (habitId: string, date: string, value: number) =>
  req<HabitView>("PUT", `/api/checkins/${habitId}/${date}`, { value });
export const listCheckins = (start: string, end: string) => req<Checkin[]>("GET", `/api/checkins?${q({ start, end })}`);
export const habitGrid = (id: string, start: string, end: string) => req<GridCell[]>("GET", `/api/habits/${id}/grid?${q({ start, end })}`);

// Thought records
export const listDistortions = () => req<Distortion[]>("GET", "/api/distortions");
export const createThought = (body: ThoughtIn) => req<ThoughtRecord>("POST", "/api/thought-records", body);
export const updateThought = (id: string, body: ThoughtIn) => req<ThoughtRecord>("PUT", `/api/thought-records/${id}`, body);
export const getThought = (id: string) => req<ThoughtRecord>("GET", `/api/thought-records/${id}`);
export const listThoughts = (start: string, end: string) => req<ThoughtRecord[]>("GET", `/api/thought-records?${q({ start, end })}`);
export const deleteThought = (id: string) => req<void>("DELETE", `/api/thought-records/${id}`);

// Worksheets
export const listWorksheetTemplates = () => req<WorksheetTemplate[]>("GET", "/api/worksheet-templates");
export const createWorksheet = (body: { template_id: string; date: string; entry_id: string | null; answers: Answers }) => req<Worksheet>("POST", "/api/worksheets", body);
export const updateWorksheet = (id: string, answers: Answers) => req<Worksheet>("PUT", `/api/worksheets/${id}`, { answers });
export const getWorksheet = (id: string) => req<Worksheet>("GET", `/api/worksheets/${id}`);
export const listWorksheets = (start: string, end: string) => req<Worksheet[]>("GET", `/api/worksheets?${q({ start, end })}`);
export const deleteWorksheet = (id: string) => req<void>("DELETE", `/api/worksheets/${id}`);

// Insights & export
export const getInsights = (start: string, end: string) => req<Insights>("GET", `/api/insights?${q({ start, end })}`);
export const exportMarkdown = (start: string, end: string) => req<string>("GET", `/api/export/markdown?${q({ start, end })}`);
export const markdownUrl = (start: string, end: string) => `/api/export/markdown?${q({ start, end })}`;
export const jsonBackupUrl = "/api/export/json";
export const importJson = (dump: unknown) => req<{ imported: Record<string, number> }>("POST", "/api/import/json", dump);

// Week in review. `week` is the week's Monday.
export const getReview = (week: string, today: string) => req<Review>("GET", `/api/reviews/${week}?${q({ today })}`);
export const summarizeWeek = (week: string, today: string) => req<Review>("POST", `/api/reviews/${week}/summary`, { today });
export const saveReviewAnswer = (week: string, id: string, body: { text: string; reason: string; answer: string }) =>
  req<void>("PUT", `/api/reviews/${week}/answers/${encodeURIComponent(id)}`, body);

// Cloud sync
export const cloudStatus = () => req<CloudStatus>("GET", "/api/cloud/status");
export const cloudConnect = (body: { idToken: string; refreshToken: string }) => req<CloudStatus>("POST", "/api/cloud/session", body);
export const cloudDisconnect = () => req<void>("DELETE", "/api/cloud/session");
export const cloudSync = () => req<SyncResult>("POST", "/api/cloud/sync");
