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
  quotes: {
    morning: { id: "m-q", text: "Only that day dawns.", author: "Thoreau", source: "Walden", slot: "morning", builtin: true, active: true },
    evening: { id: "own", text: "Rest now.", author: "", source: "", slot: "both", builtin: false, active: true },
  },
};
const read: HabitView = {
  id: "h1", name: "Read", kind: "numeric", unit: "pages", target: 30, frequency: "daily", per_week: null,
  start_date: "2026-12-01", archived: false, sort: 0, value_today: null, met_today: false, streak: 2, week: [2, 7],
  polarity: "good", color: null, has_goal: true, total_7d: 0,
};
const snack: HabitView = {
  ...read, id: "h2", name: "Snacking", kind: "boolean", unit: null, target: null, polarity: "bad",
  value_today: 1, met_today: false, streak: 0, week: [1, 0],
};
const screenTime: HabitView = {
  ...read, id: "h3", name: "Screen time", unit: "min", target: 60, polarity: "bad", color: "blue",
  value_today: 45, met_today: true, streak: 5, week: [0, 0],
};
const pushups: HabitView = {
  ...read, id: "h4", name: "Push-ups", unit: "reps", target: null, has_goal: false, streak: null, total_7d: 12,
};

beforeEach(() => {
  vi.resetAllMocks();
  m.getDay.mockResolvedValue(day);
  m.listHabits.mockResolvedValue([read]);
  m.listWorksheetTemplates.mockResolvedValue([
    { id: "weigh_it_up", name: "Weigh it up", when: "", title_field: "s", prompts: ["m-1"], fields: [] },
  ]);
  m.saveEntry.mockImplementation(async (date, slot, body) => ({
    id: `${date}_${slot}`, date, slot, mood: body.mood ?? null, prompt_id: body.prompt_id ?? null,
    prompt_text: body.prompt_text ?? null, fields: body.fields, created_at: "", updated_at: "",
  }));
  m.checkin.mockResolvedValue({ ...read, value_today: 20 });
});

describe("Today", () => {
  it("opens each check-in with its quote, credited when there's an author", async () => {
    renderAt(<Today />, `/?date=${D}&slot=morning`);
    expect(await screen.findByRole("figure", { name: "Quote" })).toHaveTextContent("Only that day dawns.Thoreau, Walden");
    fireEvent.click(screen.getByRole("tab", { name: "Evening" }));
    expect(await screen.findByText("Rest now.")).toBeInTheDocument();
    expect(screen.getByRole("figure", { name: "Quote" })).toHaveTextContent(/^Rest now\.$/);
  });

  it("offers the worksheet that goes with the prompt, also once the entry is saved", async () => {
    const href = `/worksheets/new/weigh_it_up?date=${D}&entry=${D}_morning`;
    renderAt(<Today />, `/?date=${D}&slot=morning`);
    expect(await screen.findByRole("link", { name: "Open Weigh it up" })).toHaveAttribute("href", href);
    fireEvent.click(screen.getByRole("radio", { name: "6" }));
    await waitFor(() => expect(m.saveEntry).toHaveBeenCalled(), { timeout: 2000 });
    await screen.findByText("Saved");
    expect(screen.getByRole("link", { name: "Open Weigh it up" })).toHaveAttribute("href", href);
  });

  it("offers no worksheet for a prompt without one", async () => {
    renderAt(<Today />, `/?date=${D}&slot=evening`);
    await screen.findByText("What went well today?");
    expect(screen.queryByText(/Want to go further/)).toBeNull();
  });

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

  it("groups good then bad habits and hides an empty group", async () => {
    m.listHabits.mockResolvedValue([snack, read]);
    renderAt(<Today />, `/?date=${D}&slot=evening`);
    const headings = await screen.findAllByRole("heading", { name: /habits$/ });
    expect(headings.map((h) => h.textContent)).toEqual(["Good habits", "Bad habits"]);
  });

  it("hides the bad group when there are no bad habits", async () => {
    renderAt(<Today />, `/?date=${D}&slot=evening`);
    expect(await screen.findByRole("heading", { name: "Good habits" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Bad habits" })).toBeNull();
  });

  it("a slipped bad habit is checked and never shown as met", async () => {
    m.listHabits.mockResolvedValue([snack]);
    renderAt(<Today />, `/?date=${D}&slot=evening`);
    const box = await screen.findByRole("checkbox", { name: "Snacking: slipped" });
    expect(box).toBeChecked();
    expect(screen.queryByLabelText("Goal met")).toBeNull();
    fireEvent.click(box);
    await waitFor(() => expect(m.checkin).toHaveBeenCalledWith("h2", D, 0));
  });

  it("bad numeric shows its limit and clean-day streak", async () => {
    m.listHabits.mockResolvedValue([screenTime]);
    renderAt(<Today />, `/?date=${D}&slot=evening`);
    expect(await screen.findByText("/ limit 60 min")).toBeInTheDocument();
    expect(screen.getByText("5 clean days")).toBeInTheDocument();
    expect(screen.queryByLabelText("Goal met")).toBeNull();
  });

  it("tracking-only habit shows its 7-day total", async () => {
    m.listHabits.mockResolvedValue([pushups]);
    renderAt(<Today />, `/?date=${D}&slot=evening`);
    expect(await screen.findByText("12 reps in the last 7 days")).toBeInTheDocument();
    expect(screen.queryByText(/^\/ /)).toBeNull();
  });

  it("morning shows habits read-only", async () => {
    renderAt(<Today />, `/?date=${D}&slot=morning`);
    expect(await screen.findByText("Read")).toBeInTheDocument();
    expect(screen.queryByRole("spinbutton")).toBeNull();
  });
});
