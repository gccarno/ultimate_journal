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
  id: "weigh_it_up", name: "Weigh it up", when: "For a belief.", title_field: "subject",
  fields: [
    { id: "subject", kind: "text", label: "What are you weighing?", hint: "" },
    { id: "balance", kind: "split", label: "Split 100 points", hint: "", left: "Helps", right: "Costs" },
  ],
};
const saved = (answers: Answers, template_id = "weigh_it_up"): Saved => ({
  id: "w1", template_id, date: todayLocal(), entry_id: null, answers, created_at: "", updated_at: "",
});
const openNew = () => renderAt(<Worksheet />, "/worksheets/new/weigh_it_up", "/worksheets/new/:templateId");
const openSaved = () => renderAt(<Worksheet />, "/worksheets/w1", "/worksheets/:id");

beforeEach(() => {
  vi.resetAllMocks();
  m.listWorksheetTemplates.mockResolvedValue([TEMPLATE]);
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
      template_id: "weigh_it_up", date: todayLocal(), answers: { subject: "Perfection", balance: 35 },
    }));
    expect(await screen.findByText("elsewhere")).toBeInTheDocument(); // navigated to /worksheets/w1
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
