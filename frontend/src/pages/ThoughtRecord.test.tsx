import { fireEvent, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import * as api from "../api";
import { renderAt } from "../test-utils";
import ThoughtRecord from "./ThoughtRecord";

vi.mock("../api");
const m = vi.mocked(api);
const D = "2026-12-09";

beforeEach(() => {
  vi.resetAllMocks();
  m.listDistortions.mockResolvedValue([
    { id: "catastrophizing", name: "Catastrophizing", description: "Expecting the worst.", example: "" },
    { id: "mind_reading", name: "Mind reading", description: "Assuming what others think.", example: "" },
  ]);
  m.createThought.mockImplementation(async (body) => ({ ...body, id: "t1", created_at: "", updated_at: "" }));
});

const fill = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });

describe("ThoughtRecord", () => {
  it("saves minimal record", async () => {
    renderAt(<ThoughtRecord />, `/thought/new?date=${D}&entry=${D}_evening`, "/thought/new");
    const save = await screen.findByRole("button", { name: "Save thought record" });
    expect(save).toBeDisabled();
    fill("Automatic thought", "I'm going to get fired");
    fireEvent.click(save);
    await waitFor(() => expect(m.createThought).toHaveBeenCalledWith({
      date: D, entry_id: `${D}_evening`, situation: "", automatic_thought: "I'm going to get fired",
      emotions: [], distortions: [], evidence_for: "", evidence_against: "", balanced_thought: "",
    }));
    expect(await screen.findByText("elsewhere")).toBeInTheDocument(); // navigated to /thought/t1
  });

  it("selected distortions are sent as ids", async () => {
    renderAt(<ThoughtRecord />, `/thought/new?date=${D}`, "/thought/new");
    fireEvent.click(await screen.findByRole("button", { name: "Catastrophizing" }));
    expect(screen.getByRole("button", { name: "Catastrophizing" })).toHaveAttribute("aria-pressed", "true");
    fill("Automatic thought", "x");
    fireEvent.click(screen.getByRole("button", { name: "Save thought record" }));
    await waitFor(() => expect(m.createThought).toHaveBeenCalled());
    expect(m.createThought.mock.calls[0][0].distortions).toEqual(["catastrophizing"]);
    expect(m.createThought.mock.calls[0][0].entry_id).toBeNull();
  });

  it("after ratings appear only for added emotions", async () => {
    renderAt(<ThoughtRecord />, `/thought/new?date=${D}`, "/thought/new");
    await screen.findByRole("button", { name: "Catastrophizing" });
    expect(screen.queryByLabelText(/after$/)).toBeNull();
    fill("Emotion", "anxious");
    fireEvent.click(screen.getByRole("button", { name: "Add emotion" }));
    fireEvent.change(screen.getByLabelText("anxious, before"), { target: { value: "80" } });
    fireEvent.change(screen.getByLabelText("anxious, after"), { target: { value: "40" } });
    fill("Automatic thought", "x");
    fireEvent.click(screen.getByRole("button", { name: "Save thought record" }));
    await waitFor(() => expect(m.createThought).toHaveBeenCalled());
    expect(m.createThought.mock.calls[0][0].emotions).toEqual([{ name: "anxious", before: 80, after: 40 }]);
  });
});
