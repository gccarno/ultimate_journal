import { fireEvent, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import * as api from "../api";
import { todayLocal } from "../lib/dates";
import { renderAt } from "../test-utils";
import type { Answers, Worksheet as Saved, WorksheetTemplate } from "../types";
import History from "./History";
import Worksheet from "./Worksheet";
import Worksheets from "./Worksheets";

vi.mock("../api");
const m = vi.mocked(api);

const TEMPLATE: WorksheetTemplate = {
  id: "weigh_it_up", name: "Weigh it up", when: "For a belief.", title_field: "subject", prompts: [],
  fields: [
    { id: "subject", kind: "text", label: "What are you weighing?", hint: "" },
    { id: "balance", kind: "split", label: "Split 100 points", hint: "", left: "Helps", right: "Costs" },
  ],
};
const PREDICT: WorksheetTemplate = {
  id: "predict_and_compare", name: "Predict and compare", when: "For low days.", title_field: "expectation", prompts: [],
  fields: [
    { id: "expectation", kind: "text", label: "What do you expect?", hint: "" },
    {
      id: "activities", kind: "rows", label: "What will you try?", hint: "", add: "Add an activity",
      columns: [{ id: "activity", kind: "text", label: "Activity" }, { id: "expected", kind: "rating", label: "Expected" }],
      later: { label: "How did it go?", hint: "", columns: [{ id: "actual", kind: "rating", label: "Actual" }] },
    },
  ],
};
const saved = (answers: Answers, template_id = "weigh_it_up"): Saved => ({
  id: "w1", template_id, date: todayLocal(), entry_id: null, answers, created_at: "", updated_at: "",
});
const openNew = () => renderAt(<Worksheet />, "/worksheets/new/weigh_it_up", "/worksheets/new/:templateId");
const openSaved = () => renderAt(<Worksheet />, "/worksheets/w1", "/worksheets/:id");

beforeEach(() => {
  vi.resetAllMocks();
  m.listWorksheetTemplates.mockResolvedValue([TEMPLATE, PREDICT]);
  m.listEntries.mockResolvedValue([]);
  m.listThoughts.mockResolvedValue([]);
  m.updateWorksheet.mockImplementation(async (_id, answers) => saved(answers));
});

describe("Worksheet", () => {
  it("saves a new worksheet once its subject is filled in", async () => {
    m.createWorksheet.mockResolvedValue(saved({}));
    openNew();
    const save = await screen.findByRole("button", { name: "Save worksheet" });
    expect(save).toBeDisabled();
    fireEvent.change(screen.getByLabelText("Your answer"), { target: { value: "Perfection" } });
    fireEvent.change(screen.getByRole("slider"), { target: { value: "35" } });
    fireEvent.click(save);
    await waitFor(() => expect(m.createWorksheet).toHaveBeenCalledWith({
      template_id: "weigh_it_up", date: todayLocal(), entry_id: null, answers: { subject: "Perfection", balance: 35 },
    }));
    expect(await screen.findByText("elsewhere")).toBeInTheDocument(); // navigated to /worksheets/w1
  });

  it("opened from a check-in, keeps its day and links back", async () => {
    m.createWorksheet.mockResolvedValue(saved({}));
    renderAt(<Worksheet />, "/worksheets/new/weigh_it_up?date=2026-12-09&entry=2026-12-09_morning", "/worksheets/new/:templateId");
    expect(await screen.findByRole("link", { name: "morning check-in" })).toHaveAttribute("href", "/?date=2026-12-09&slot=morning");
    fireEvent.change(screen.getByLabelText("Your answer"), { target: { value: "x" } });
    fireEvent.click(screen.getByRole("button", { name: "Save worksheet" }));
    await waitFor(() => expect(m.createWorksheet).toHaveBeenCalledWith({
      template_id: "weigh_it_up", date: "2026-12-09", entry_id: "2026-12-09_morning", answers: { subject: "x" },
    }));
  });

  it("the split is unset until touched, and a click at the middle counts as 50", async () => {
    openNew();
    const slider = await screen.findByRole("slider");
    expect(slider).toHaveAttribute("aria-valuetext", "Not set");
    fireEvent.click(slider);
    expect(slider).toHaveAttribute("aria-valuetext", "Helps 50, Costs 50");
  });

  it("reopens with saved answers and autosaves edits without unknown ones", async () => {
    m.getWorksheet.mockResolvedValue(saved({ subject: "a", balance: 20, added_later: "x" }));
    openSaved();
    const box = await screen.findByLabelText("Your answer");
    expect(box).toHaveValue("a");
    expect(screen.getByRole("slider")).toHaveValue("20");
    fireEvent.change(box, { target: { value: "ab" } });
    fireEvent.blur(box);
    await waitFor(() => expect(m.updateWorksheet).toHaveBeenCalledWith("w1", { subject: "ab", balance: 20 }));
    expect(await screen.findByText("Saved")).toBeInTheDocument();
  });

  it("deletes only after confirming", async () => {
    m.getWorksheet.mockResolvedValue(saved({ subject: "a" }));
    m.deleteWorksheet.mockResolvedValue(undefined);
    openSaved();
    fireEvent.click(await screen.findByRole("button", { name: "Delete" }));
    expect(m.deleteWorksheet).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Yes, delete" }));
    await waitFor(() => expect(m.deleteWorksheet).toHaveBeenCalledWith("w1"));
    expect(await screen.findByText("elsewhere")).toBeInTheDocument();
  });

  it("shows a worksheet from a newer version read-only", async () => {
    m.getWorksheet.mockResolvedValue(saved({ big_question: "why" }, "from_the_future"));
    openSaved();
    expect(await screen.findByText("why")).toBeInTheDocument();
    expect(screen.queryByRole("textbox")).toBeNull();
  });
});

describe("a worksheet with a list", () => {
  it("saves the filled-in rows and leaves out blank ones", async () => {
    m.createWorksheet.mockResolvedValue(saved({}));
    renderAt(<Worksheet />, "/worksheets/new/predict_and_compare", "/worksheets/new/:templateId");
    fireEvent.change(await screen.findByLabelText("Your answer"), { target: { value: "No fun" } });
    fireEvent.change(screen.getByLabelText("Activity"), { target: { value: "Walk" } });
    fireEvent.change(screen.getByLabelText("Expected, row 1"), { target: { value: "20" } });
    fireEvent.click(screen.getByRole("button", { name: "Add an activity" }));
    expect(screen.getAllByLabelText("Activity")).toHaveLength(2);
    fireEvent.click(screen.getByRole("button", { name: "Save worksheet" }));
    await waitFor(() => expect(m.createWorksheet).toHaveBeenCalled());
    expect(m.createWorksheet.mock.calls[0][0].answers).toEqual({ expectation: "No fun", activities: [{ activity: "Walk", expected: 20 }] });
  });

  it("rates a row later without losing columns it doesn't know", async () => {
    m.getWorksheet.mockResolvedValue(saved({ expectation: "x", activities: [{ activity: "Walk", expected: 20, added_later: "keep" }] }, "predict_and_compare"));
    openSaved();
    fireEvent.change(await screen.findByLabelText("Actual, row 1"), { target: { value: "60" } });
    await waitFor(() => expect(m.updateWorksheet).toHaveBeenCalledWith("w1", {
      expectation: "x", activities: [{ activity: "Walk", expected: 20, added_later: "keep", actual: 60 }],
    }), { timeout: 2000 });
  });

  it("is listed under To finish until every named row is rated", async () => {
    const rows = [{ activity: "Walk", actual: 60 }, { activity: "Cook" }, { activity: " ", expected: 5 }];
    m.listWorksheets.mockResolvedValue([
      { ...saved({ expectation: "Open one", activities: rows }, "predict_and_compare"), id: "a" },
      { ...saved({ expectation: "Done one", activities: rows.slice(0, 1) }, "predict_and_compare"), id: "b" },
    ]);
    renderAt(<Worksheets />);
    const open = await screen.findByRole("region", { name: "To finish" });
    expect(open).toHaveTextContent("Open one");
    expect(open).toHaveTextContent("1 left to rate");
    expect(open).not.toHaveTextContent("Done one");
    expect(screen.getByRole("region", { name: "Last 90 days" })).toHaveTextContent("Done one");
  });
});

describe("worksheet lists", () => {
  it("Worksheets offers the thought record and every template, and lists saved ones", async () => {
    m.listWorksheets.mockResolvedValue([saved({ subject: "Perfection" })]);
    renderAt(<Worksheets />);
    expect(await screen.findByRole("link", { name: "Weigh it up" })).toHaveAttribute("href", "/worksheets/new/weigh_it_up");
    expect(screen.getByRole("link", { name: "Thought record" })).toHaveAttribute("href", "/thought/new");
    expect(await screen.findByRole("link", { name: "Perfection" })).toHaveAttribute("href", "/worksheets/w1");
  });

  it("History lists the month's worksheets", async () => {
    m.listWorksheets.mockResolvedValue([saved({ subject: "Perfection" })]);
    renderAt(<History />);
    expect(await screen.findByRole("link", { name: /Weigh it up: Perfection/ })).toHaveAttribute("href", "/worksheets/w1");
  });
});
