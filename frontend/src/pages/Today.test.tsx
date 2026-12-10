import { fireEvent, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import * as api from "../api";
import { renderAt } from "../test-utils";
import type { Day, HabitView } from "../types";
import Today from "./Today";

vi.mock("../api");
const m = vi.mocked(api);
const D = "2026-12-09";

const day: Day = {
  date: D, morning: null, evening: null,
  suggested: {
    morning: { id: "m-1", text: "What's one worry about today?", slot: "morning", technique: "evidence", builtin: true, active: true },
    evening: { id: "e-1", text: "What went well today?", slot: "evening", technique: "gratitude", builtin: true, active: true },
  },
};
const read: HabitView = {
  id: "h1", name: "Read", kind: "numeric", unit: "pages", target: 30, frequency: "daily", per_week: null,
  start_date: "2026-12-01", archived: false, sort: 0, value_today: null, met_today: false, streak: 2, week: [2, 7],
};

beforeEach(() => {
  vi.resetAllMocks();
  m.getDay.mockResolvedValue(day);
  m.listHabits.mockResolvedValue([read]);
  m.saveEntry.mockImplementation(async (date, slot, body) => ({
    id: `${date}_${slot}`, date, slot, mood: body.mood ?? null, prompt_id: body.prompt_id ?? null,
    prompt_text: body.prompt_text ?? null, fields: body.fields, created_at: "", updated_at: "",
  }));
  m.checkin.mockResolvedValue({ ...read, value_today: 20 });
});

describe("Today", () => {
  it("first save sends suggested prompt", async () => {
    renderAt(<Today />, `/?date=${D}&slot=morning`);
    expect(await screen.findByText("What's one worry about today?")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("radio", { name: "6" }));
    await waitFor(() => expect(m.saveEntry).toHaveBeenCalled(), { timeout: 2000 });
    expect(m.saveEntry).toHaveBeenLastCalledWith(D, "morning", expect.objectContaining({
      mood: 6, prompt_id: "m-1", prompt_text: "What's one worry about today?",
    }));
  });

  it("typing autosaves after debounce", async () => {
    renderAt(<Today />, `/?date=${D}&slot=morning`);
    const box = await screen.findByLabelText("Intention");
    fireEvent.change(box, { target: { value: "Stay focused" } });
    expect(m.saveEntry).not.toHaveBeenCalled();
    await waitFor(() => expect(m.saveEntry).toHaveBeenCalledTimes(1), { timeout: 2000 });
    expect(m.saveEntry.mock.calls[0][2].fields).toEqual({ intention: "Stay focused", answer: "" });
    expect(await screen.findByText("Saved")).toBeInTheDocument();
  });

  it("numeric habit shows target and saves value", async () => {
    renderAt(<Today />, `/?date=${D}&slot=evening`);
    const input = await screen.findByLabelText("Read");
    expect(screen.getByText("/ 30 pages")).toBeInTheDocument();
    fireEvent.change(input, { target: { value: "20" } });
    fireEvent.blur(input);
    await waitFor(() => expect(m.checkin).toHaveBeenCalledWith("h1", D, 20));
  });

  it("evening tab has thought record link", async () => {
    renderAt(<Today />, `/?date=${D}&slot=evening`);
    const link = await screen.findByRole("link", { name: "Open a thought record" });
    expect(link).toHaveAttribute("href", `/thought/new?date=${D}&entry=${D}_evening`);
  });

  it("morning shows habits read-only", async () => {
    renderAt(<Today />, `/?date=${D}&slot=morning`);
    expect(await screen.findByText("Read")).toBeInTheDocument();
    expect(screen.queryByRole("spinbutton")).toBeNull();
  });
});
