export type Slot = "morning" | "evening";

export interface Prompt { id: string; text: string; slot: Slot; technique: string; builtin: boolean; active: boolean }

export type QuoteSlot = Slot | "both";
export interface Quote {
  id: string; text: string; author: string; source: string; slot: QuoteSlot; builtin: boolean; active: boolean;
}

export interface Entry {
  id: string; date: string; slot: Slot; mood: number | null;
  prompt_id: string | null; prompt_text: string | null;
  fields: Record<string, string>; created_at: string; updated_at: string;
}

export interface Day {
  date: string; morning: Entry | null; evening: Entry | null;
  suggested: { morning: Prompt | null; evening: Prompt | null };
  quotes: Record<Slot, Quote | null>;
}

export interface EntryIn { mood?: number | null; prompt_id?: string; prompt_text?: string; fields: Record<string, string> }

export interface Habit {
  id: string; name: string; kind: "boolean" | "numeric"; unit: string | null; target: number | null;
  frequency: "daily" | "weekly"; per_week: number | null; start_date: string; archived: boolean; sort: number;
  /** good: build it; bad: break it (a tick is a slip, a target is a limit). */
  polarity: "good" | "bad";
  /** Swatch name, or null for the polarity default (see lib/habitColor). */
  color: string | null;
}
export interface HabitView extends Habit {
  value_today: number | null; met_today: boolean;
  /** null: tracking only (a number habit without a target). */
  streak: number | null;
  /** Good: [days met, goal]. Bad: [slip days, slips allowed]. Tracking only: [0, 0]. */
  week: [number, number];
  has_goal: boolean;
  total_7d: number;
}
export type HabitIn = Omit<Habit, "id" | "archived" | "sort"> & { sort?: number };
export interface GridCell { date: string; value: number | null; met: boolean; before_start: boolean }
export interface Checkin { habit_id: string; date: string; value: number }

export interface Emotion { name: string; before: number; after: number | null }
export interface ThoughtIn {
  date: string; entry_id?: string | null; situation: string; automatic_thought: string;
  emotions: Emotion[]; distortions: string[]; evidence_for: string; evidence_against: string; balanced_thought: string;
}
export interface ThoughtRecord extends ThoughtIn { id: string; created_at: string; updated_at: string }
export interface Distortion { id: string; name: string; description: string; example: string }

interface FieldBase { id: string; label: string; hint: string }
export type WorksheetField =
  | (FieldBase & { kind: "text" })
  /** 100 points shared by two sides; the answer is the left side's points. */
  | (FieldBase & { kind: "split"; left: string; right: string })
  | RowsField;
export interface Column { id: string; kind: "text" | "rating"; label: string }
/** A list you add to; the first column names the row. `later` columns are filled in after the fact, as their own step. */
export type RowsField = FieldBase & {
  kind: "rows"; add: string; columns: Column[]; later: { label: string; hint: string; columns: Column[] } | null;
};
/** Keyed by column id. A newer version may have saved columns this one doesn't know. */
export type Row = Record<string, unknown>;
export interface WorksheetTemplate { id: string; name: string; when: string; title_field: string; prompts: string[]; fields: WorksheetField[] }
/** Keyed by field id. A newer version may have saved answers this one doesn't know. */
export type Answers = Record<string, unknown>;
export interface Worksheet {
  id: string; template_id: string; date: string; entry_id: string | null; answers: Answers;
  created_at: string; updated_at: string;
}

export interface Insights {
  mood: { date: string; morning: number | null; evening: number | null }[];
  habits: { habit_id: string; name: string; met: number; possible: number; rate: number; polarity: "good" | "bad"; color: string | null }[];
  habit_totals: { habit_id: string; name: string; unit: string | null; color: string | null; polarity: "good" | "bad"; total: number }[];
  distortions: { id: string; name: string; count: number }[];
  emotion_shift: { records: number; avg_before: number | null; avg_after: number | null };
}

export type Trend = "better" | "worse" | "steady" | "up" | "down" | "early";
export interface WeekFigure { week: string; value: number; of: number | null }
export interface HabitTrend {
  habit_id: string; name: string; polarity: "good" | "bad"; color: string | null; unit: string | null;
  /** goal: times met, of possible. slips: slip days, of the most allowed. total: a tracked amount. */
  measure: "goal" | "slips" | "total";
  /** Eight weeks, oldest first, ending with the reviewed one. null: before the habit began. */
  weeks: (WeekFigure | null)[];
  /** null: the week isn't over. */
  trend: Trend | null;
}
export interface ReviewPrompt { id: string; text: string; reason: string; answer: string }
export interface Review {
  week: string; end: string; finished: boolean; has_entries: boolean;
  summary: string; habit_comment: string; summarized_at: string | null;
  habits: HabitTrend[]; prompts: ReviewPrompt[];
}

export interface CloudStatus {
  configured: boolean;
  connected: boolean;
  email: string | null;
  lastSync: string | null;
  lastError: string | null;
  pending: number;
  syncing: boolean;
  firebase: import("./lib/firebase").FirebaseWebConfig | null;
}
export interface SyncResult { pushed: Record<string, number>; pulled: Record<string, number>; status: CloudStatus }
