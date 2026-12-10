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
};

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
