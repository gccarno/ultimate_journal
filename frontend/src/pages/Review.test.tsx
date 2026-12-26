import { fireEvent, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import * as api from "../api";
import { renderAt } from "../test-utils";
import type { HabitTrend, Review as Data } from "../types";
import Review from "./Review";

vi.mock("../api");
const m = vi.mocked(api);
const W = "2026-12-14";
const prompt = (id: string, answer = "") => ({ id, text: `Question ${id}?`, reason: `Because ${id}`, answer });
const habit = (over: Partial<HabitTrend>): HabitTrend => ({
  habit_id: "h1", name: "Run", polarity: "good", color: null, unit: null, measure: "goal", trend: "better",
  weeks: [null, null, null, null, null, null, { week: "2026-12-07", value: 1, of: 3 }, { week: W, value: 3, of: 3 }], ...over,
});
const review = (over: Partial<Data> = {}): Data => ({
  week: W, end: "2026-12-20", finished: true, has_entries: true, summary: "", habit_comment: "", summarized_at: null,
  habits: [], prompts: [prompt("a"), prompt("b")], ...over,
});
const open = (week = W) => renderAt(<Review />, `/review/${week}`, "/review/:week");
const ask = () => screen.findByRole("button", { name: "Summarize my week with Claude" });

beforeEach(() => {
  vi.resetAllMocks();
  vi.useFakeTimers({ toFake: ["Date"], now: new Date(2026, 11, 22, 12) }); // a Tuesday
  m.getReview.mockResolvedValue(review());
  m.saveReviewAnswer.mockResolvedValue(undefined);
});
afterEach(() => vi.useRealTimers());

describe("Review", () => {
  it("sends a bad or future week to the one to look back on", async () => {
    for (const bad of ["2026-12-15", "2026-12-28", "nonsense"]) {
      const { unmount } = open(bad);
      await waitFor(() => expect(m.getReview).toHaveBeenLastCalledWith(W, "2026-12-22"));
      unmount();
    }
  });

  it("goes back a week, and never past this one", async () => {
    open("2026-12-21");
    expect(await screen.findByRole("button", { name: "Previous week" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Next week" })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Previous week" }));
    await waitFor(() => expect(m.getReview).toHaveBeenLastCalledWith(W, "2026-12-22"));
    expect(await screen.findByRole("button", { name: "Next week" })).toBeInTheDocument();
  });

  it("puts each habit's figure and trend in words", async () => {
    m.getReview.mockResolvedValue(review({ habits: [
      habit({}),
      habit({ habit_id: "h2", name: "Snacks", polarity: "bad", measure: "slips", trend: "worse", weeks: [{ week: W, value: 1, of: 2 }] }),
      habit({ habit_id: "h3", name: "Coffee", unit: "cups", measure: "total", trend: "up", weeks: [{ week: W, value: 12, of: null }] }),
      habit({ habit_id: "h4", name: "Phone", polarity: "bad", trend: "early", weeks: [{ week: W, value: 6, of: 7 }] }),
    ] }));
    open();
    const list = within((await screen.findByRole("region", { name: "Habits over eight weeks" })).querySelector("ul")!);
    const [run, snacks, coffee, phone] = list.getAllByRole("listitem");
    expect(run).toHaveTextContent("3 of 3");
    expect(run).toHaveTextContent("Getting better");
    expect(snacks).toHaveTextContent("1 slip day, 2 allowed");
    expect(snacks).toHaveTextContent("Slipping");
    expect(coffee).toHaveTextContent("12 cups");
    expect(coffee).toHaveTextContent("Up");
    expect(phone).toHaveTextContent("6 of 7 clean");
    expect(phone).toHaveTextContent("Too early to tell");
  });

  it("shows no trend for a week that isn't over", async () => {
    m.getReview.mockResolvedValue(review({ finished: false, habits: [habit({ trend: null })] }));
    open();
    expect(await screen.findByText("So far")).toBeInTheDocument();
  });

  it("asks Claude only on a click, then shows the summary and its prompts", async () => {
    let answer!: (r: Data) => void;
    m.summarizeWeek.mockReturnValue(new Promise((done) => { answer = done; }));
    open();
    const button = await ask();
    expect(m.summarizeWeek).not.toHaveBeenCalled();
    fireEvent.click(button);
    expect(await screen.findByText("Reading your week…")).toBeInTheDocument();
    expect(button).toBeDisabled();
    answer(review({
      summary: "A steady week.", habit_comment: "Running is up.", summarized_at: "2026-12-22T10:00:00Z", prompts: [prompt("c")] }));
    expect(await screen.findByText("A steady week.")).toBeInTheDocument();
    expect(m.summarizeWeek).toHaveBeenCalledWith(W, "2026-12-22");
    expect(screen.getByText("Running is up.")).toBeInTheDocument();
    expect(screen.getByRole("checkbox", { name: "Question c?" })).toBeInTheDocument();
    expect(screen.queryByRole("checkbox", { name: "Question a?" })).toBeNull();
    expect(screen.getByRole("button", { name: "Write a new summary" })).toBeEnabled();
  });

  it("can't send an empty week", async () => {
    m.getReview.mockResolvedValue(review({ has_entries: false }));
    open();
    expect(await ask()).toBeDisabled();
    expect(screen.getByText("Nothing is written in this week yet.")).toBeInTheDocument();
  });

  it("says why it failed and keeps the old summary", async () => {
    m.getReview.mockResolvedValue(review({ summary: "The old one." }));
    m.summarizeWeek.mockRejectedValue(new Error("You've reached your Claude usage limit. Try again later."));
    open();
    fireEvent.click(await screen.findByRole("button", { name: "Write a new summary" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("usage limit");
    expect(screen.getByText("The old one.")).toBeInTheDocument();
  });

  it("opens an answer when a prompt is picked, and saves it", async () => {
    open();
    expect(await screen.findByRole("checkbox", { name: "Question a?" })).not.toBeChecked();
    expect(screen.queryByLabelText("Your answer")).toBeNull();
    fireEvent.click(screen.getByRole("checkbox", { name: "Question a?" }));
    const box = screen.getByLabelText("Your answer");
    fireEvent.change(box, { target: { value: "The run" } });
    fireEvent.blur(box);
    await waitFor(() => expect(m.saveReviewAnswer).toHaveBeenCalledWith(W, "a", { text: "Question a?", reason: "Because a", answer: "The run" }));
    expect(await screen.findByText("Saved")).toBeInTheDocument();
    expect(screen.getByRole("checkbox", { name: "Question a?" })).toBeDisabled(); // written answers stay in view
  });

  it("starts with answered prompts open", async () => {
    m.getReview.mockResolvedValue(review({ prompts: [prompt("a", "Already said"), prompt("b")] }));
    open();
    expect(await screen.findByLabelText("Your answer")).toHaveValue("Already said");
  });

  it("brings back a prompt that was replaced while it was being answered", async () => {
    m.summarizeWeek.mockResolvedValue(review({ summary: "New.", prompts: [prompt("c")] }));
    open();
    fireEvent.click(await screen.findByRole("checkbox", { name: "Question a?" }));
    fireEvent.click(await ask());
    fireEvent.change(screen.getByLabelText("Your answer"), { target: { value: "Still typing" } });
    m.getReview.mockResolvedValue(review({ summary: "New.", prompts: [prompt("c"), prompt("a", "Still typing")] }));
    await waitFor(() => expect(m.saveReviewAnswer).toHaveBeenCalledWith(W, "a", expect.objectContaining({ answer: "Still typing" })));
    expect(await screen.findByLabelText("Your answer")).toHaveValue("Still typing");
  });
});
