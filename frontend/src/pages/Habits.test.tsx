import { fireEvent, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import * as api from "../api";
import { renderAt } from "../test-utils";
import type { HabitView } from "../types";
import Habits from "./Habits";

vi.mock("../api");
const m = vi.mocked(api);

const med: HabitView = {
  id: "h1", name: "Meditate", kind: "boolean", unit: null, target: null, frequency: "daily", per_week: null,
  start_date: "2026-12-01", archived: false, sort: 0, value_today: 1, met_today: true, streak: 4, week: [3, 7],
  polarity: "good", color: null, has_goal: true, total_7d: 1,
};
const snack: HabitView = { ...med, id: "h2", name: "Snacking", polarity: "bad", value_today: 0, met_today: true };

beforeEach(() => {
  vi.resetAllMocks();
  m.listHabits.mockResolvedValue([med]);
  m.habitGrid.mockResolvedValue([]);
  m.createHabit.mockResolvedValue(med);
  m.patchHabit.mockResolvedValue({ ...med, archived: true });
});

describe("Habits", () => {
  it("numeric fields appear only for numeric", async () => {
    renderAt(<Habits />, "/habits", "/habits");
    await screen.findByText("Meditate");
    expect(screen.queryByLabelText("Target")).toBeNull();
    fireEvent.click(screen.getByLabelText("An amount"));
    expect(screen.getByLabelText("Target")).toBeInTheDocument();
    expect(screen.getByLabelText("Unit")).toBeInTheDocument();
  });

  it("weekly shows per-week", async () => {
    renderAt(<Habits />, "/habits", "/habits");
    await screen.findByText("Meditate");
    expect(screen.queryByLabelText("Times per week")).toBeNull();
    fireEvent.change(screen.getByLabelText("How often"), { target: { value: "weekly" } });
    expect(screen.getByLabelText("Times per week")).toBeInTheDocument();
  });

  it("creates a numeric weekly habit starting today", async () => {
    vi.useFakeTimers({ toFake: ["Date"] });
    vi.setSystemTime(new Date(2026, 11, 9, 9));
    renderAt(<Habits />, "/habits", "/habits");
    await screen.findByText("Meditate");
    fireEvent.change(screen.getByLabelText("Name"), { target: { value: "Run" } });
    fireEvent.click(screen.getByLabelText("An amount"));
    fireEvent.change(screen.getByLabelText("Target"), { target: { value: "5" } });
    fireEvent.change(screen.getByLabelText("Unit"), { target: { value: "km" } });
    fireEvent.change(screen.getByLabelText("How often"), { target: { value: "weekly" } });
    fireEvent.change(screen.getByLabelText("Times per week"), { target: { value: "3" } });
    fireEvent.click(screen.getByRole("button", { name: "Add habit" }));
    await waitFor(() => expect(m.createHabit).toHaveBeenCalledWith({
      name: "Run", kind: "numeric", target: 5, unit: "km", frequency: "weekly", per_week: 3, start_date: "2026-12-09",
      polarity: "good", color: null,
    }));
    vi.useRealTimers();
  });

  it("archive hides habit", async () => {
    renderAt(<Habits />, "/habits", "/habits");
    await screen.findByText("Meditate");
    m.listHabits.mockResolvedValue([]);
    fireEvent.click(screen.getByRole("button", { name: "Archive Meditate" }));
    await waitFor(() => expect(m.patchHabit).toHaveBeenCalledWith("h1", { archived: true }));
    await waitFor(() => expect(screen.queryByText("Meditate")).toBeNull());
  });
});

describe("Habits: good and bad", () => {
  it("lists good and bad habits in two groups", async () => {
    m.listHabits.mockResolvedValue([snack, med]);
    renderAt(<Habits />, "/habits", "/habits");
    await screen.findByText("Meditate");
    expect(screen.getByRole("heading", { name: "Good habits" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Bad habits" })).toBeInTheDocument();
  });

  it("creates a bad tracking-only number habit with a chosen color", async () => {
    vi.useFakeTimers({ toFake: ["Date"] });
    vi.setSystemTime(new Date(2026, 11, 9, 9));
    renderAt(<Habits />, "/habits", "/habits");
    await screen.findByText("Meditate");
    fireEvent.change(screen.getByLabelText("Name"), { target: { value: "Screen time" } });
    fireEvent.click(screen.getByLabelText("Bad (break it)"));
    fireEvent.click(screen.getByLabelText("An amount"));
    expect(screen.getByLabelText("Limit")).toBeInTheDocument();
    expect(screen.getByText("Leave empty to just track")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Unit"), { target: { value: "min" } });
    fireEvent.click(screen.getByRole("button", { name: "blue" }));
    expect(screen.getByRole("button", { name: "blue" })).toHaveAttribute("aria-pressed", "true");
    fireEvent.click(screen.getByRole("button", { name: "Add habit" }));
    await waitFor(() => expect(m.createHabit).toHaveBeenCalledWith({
      name: "Screen time", kind: "numeric", target: null, unit: "min", frequency: "daily", start_date: "2026-12-09",
      polarity: "bad", color: "blue",
    }));
    vi.useRealTimers();
  });

  it("weekly bad habit counts slip days and allows 0", async () => {
    renderAt(<Habits />, "/habits", "/habits");
    await screen.findByText("Meditate");
    fireEvent.click(screen.getByLabelText("Bad (break it)"));
    fireEvent.change(screen.getByLabelText("How often"), { target: { value: "weekly" } });
    const per = screen.getByLabelText("At most N slip days a week");
    expect([...(per as HTMLSelectElement).options].map((o) => o.value)).toEqual(["0", "1", "2", "3", "4", "5", "6"]);
  });

  it("Default clears a chosen color when editing", async () => {
    m.listHabits.mockResolvedValue([{ ...med, color: "teal" }]);
    m.patchHabit.mockResolvedValue(med);
    renderAt(<Habits />, "/habits", "/habits");
    await screen.findByText("Meditate");
    fireEvent.click(screen.getByRole("button", { name: "Edit Meditate" }));
    fireEvent.click(screen.getByRole("button", { name: "Default" }));
    fireEvent.click(screen.getByRole("button", { name: "Save habit" }));
    await waitFor(() => expect(m.patchHabit).toHaveBeenCalledWith("h1", expect.objectContaining({ color: null, polarity: "good" })));
  });
});
