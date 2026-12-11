export type Slot = "morning" | "evening";

export interface Prompt { id: string; text: string; slot: Slot; technique: string; builtin: boolean; active: boolean }

export interface Entry {
  id: string; date: string; slot: Slot; mood: number | null;
  prompt_id: string | null; prompt_text: string | null;
  fields: Record<string, string>; created_at: string; updated_at: string;
}

export interface Day {
  date: string; morning: Entry | null; evening: Entry | null;
  suggested: { morning: Prompt | null; evening: Prompt | null };
}

export interface EntryIn { mood?: number | null; prompt_id?: string; prompt_text?: string; fields: Record<string, string> }

export interface Habit {
  id: string; name: string; kind: "boolean" | "numeric"; unit: string | null; target: number | null;
  frequency: "daily" | "weekly"; per_week: number | null; start_date: string; archived: boolean; sort: number;
}
export interface HabitView extends Habit {
  value_today: number | null; met_today: boolean; streak: number; week: [number, number];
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

export interface Insights {
  mood: { date: string; morning: number | null; evening: number | null }[];
  habits: { habit_id: string; name: string; met: number; possible: number; rate: number }[];
  distortions: { id: string; name: string; count: number }[];
  emotion_shift: { records: number; avg_before: number | null; avg_after: number | null };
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
