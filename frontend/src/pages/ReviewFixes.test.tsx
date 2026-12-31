/* Regression tests for the final branch review (stale drafts, midnight, restore). */
import { fireEvent, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import * as api from "../api";
import { newClient, renderAt } from "../test-utils";
import type { Day, ThoughtRecord as TR } from "../types";
import Export from "./Export";
import ThoughtRecord from "./ThoughtRecord";
import Today from "./Today";

vi.mock("../api");
const m = vi.mocked(api);
const D = "2026-12-09";

const tr = (thought: string): TR => ({
  id: "t1", date: D, entry_id: null, situation: "", automatic_thought: thought, emotions: [], distortions: [],
  evidence_for: "", evidence_against: "", balanced_thought: "", created_at: "", updated_at: "",
});
const day = (answer: string | null): Day => ({
  date: D, evening: null,
  morning: answer === null ? null : {
    id: `${D}_morning`, date: D, slot: "morning", mood: null, prompt_id: "p", prompt_text: "Q?",
    fields: { intention: "", answer }, created_at: "", updated_at: "",
  },
  quotes: { morning: null, evening: null }, suggested: { morning: answer === null ? { id: "p", text: "Q?", slot: "morning", technique: "x", builtin: true, active: true } : null, evening: null },
});

beforeEach(() => {
  vi.resetAllMocks();
  m.listDistortions.mockResolvedValue([]);
  m.listHabits.mockResolvedValue([]);
  m.saveEntry.mockImplementation(async (date, slot, b) => ({
    id: `${date}_${slot}`, date, slot, mood: b.mood ?? null, prompt_id: "p", prompt_text: "Q?", fields: b.fields, created_at: "", updated_at: "",
  }));
});
afterEach(() => vi.useRealTimers());

describe("review fixes", () => {
  it("reopening a thought record shows the server's latest text, not the cached copy", async () => {
    const qc = newClient();
    qc.setQueryData(["thought", "t1"], tr("old text"));
    m.getThought.mockResolvedValue(tr("newer text"));
    renderAt(<ThoughtRecord />, "/thought/t1", "/thought/:id", qc);
    await waitFor(() => expect(screen.getByLabelText("Automatic thought")).toHaveValue("newer text"));
  });

  it("thought record autosave writes the saved record into the cache", async () => {
    const qc = newClient();
    m.getThought.mockResolvedValue(tr("a"));
    m.updateThought.mockImplementation(async (_id, body) => ({ ...tr(""), ...body }));
    renderAt(<ThoughtRecord />, "/thought/t1", "/thought/:id", qc);
    const box = await screen.findByLabelText("Automatic thought");
    fireEvent.change(box, { target: { value: "ab" } });
    await waitFor(() => expect(m.updateThought).toHaveBeenCalled(), { timeout: 2000 });
    await waitFor(() => expect(qc.getQueryData<TR>(["thought", "t1"])?.automatic_thought).toBe("ab"));
  });

  it("Today starts the draft from fresh data, not a stale cached day", async () => {
    const qc = newClient();
    qc.setQueryData(["day", D], day(null));
    m.getDay.mockResolvedValue(day("restored answer"));
    renderAt(<Today />, `/?date=${D}&slot=morning`, "/", qc);
    await waitFor(() => expect(screen.getByLabelText("Your answer")).toHaveValue("restored answer"));
  });

  it("restore invalidates cached data", async () => {
    const qc = newClient();
    qc.setQueryData(["day", D], day("x"));
    m.importJson.mockResolvedValue({ imported: { entries: 1, habits: 0, checkins: 0, thought_records: 0, prompts: 0 } });
    renderAt(<Export />, "/export", "/export", qc);
    const file = new File(["{\"version\":1}"], "b.json", { type: "application/json" });
    fireEvent.change(screen.getByLabelText("Restore from a JSON backup"), { target: { files: [file] } });
    await screen.findByText(/Restored 1 entry/);
    expect(qc.getQueryState(["day", D])?.isInvalidated).toBe(true);
  });

  it("Today keeps the day it opened on when the clock passes midnight", async () => {
    vi.useFakeTimers({ toFake: ["Date"] });
    vi.setSystemTime(new Date(2026, 11, 9, 23, 59));
    m.getDay.mockImplementation(async (date) => ({ ...day(null), date }));
    renderAt(<Today />, "/?slot=evening", "/");
    const box = await screen.findByLabelText("What went well");
    vi.setSystemTime(new Date(2026, 11, 10, 0, 1));
    fireEvent.change(box, { target: { value: "late thoughts" } });
    await waitFor(() => expect(m.saveEntry).toHaveBeenCalledTimes(1), { timeout: 2000 });
    fireEvent.change(screen.getByLabelText("What went well"), { target: { value: "late thoughts, more" } });
    await waitFor(() => expect(m.saveEntry).toHaveBeenCalledTimes(2), { timeout: 2000 });
    expect(m.saveEntry.mock.calls.map((c) => c[0])).toEqual([D, D]);
  });
});
