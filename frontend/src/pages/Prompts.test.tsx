import { fireEvent, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import * as api from "../api";
import { renderAt } from "../test-utils";
import type { Prompt } from "../types";
import Prompts from "./Prompts";

vi.mock("../api");
const m = vi.mocked(api);

const mine: Prompt = { id: "c1", text: "What matters today?", slot: "morning", technique: "values", builtin: false, active: true };
const built: Prompt = { id: "b1", text: "Built-in one", slot: "morning", technique: "gratitude", builtin: true, active: true };

beforeEach(() => {
  vi.resetAllMocks();
  m.listPrompts.mockResolvedValue([built, mine]);
  m.patchPrompt.mockResolvedValue({ ...mine, text: "What matters most?" });
});

describe("Prompts", () => {
  it("edits a custom prompt's text", async () => {
    renderAt(<Prompts />, "/prompts", "/prompts");
    await screen.findByText("What matters today?");
    fireEvent.click(screen.getByRole("button", { name: "Edit What matters today?" }));
    const box = screen.getByLabelText("Prompt text");
    fireEvent.change(box, { target: { value: "  What matters most?  " } });
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    await waitFor(() => expect(m.patchPrompt).toHaveBeenCalledWith("c1", { text: "What matters most?" }));
  });

  it("can't save empty text, and cancel leaves it alone", async () => {
    renderAt(<Prompts />, "/prompts", "/prompts");
    await screen.findByText("What matters today?");
    fireEvent.click(screen.getByRole("button", { name: "Edit What matters today?" }));
    fireEvent.change(screen.getByLabelText("Prompt text"), { target: { value: "  " } });
    expect(screen.getByRole("button", { name: "Save" })).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    expect(screen.getByText("What matters today?")).toBeInTheDocument();
    expect(m.patchPrompt).not.toHaveBeenCalled();
  });

  it("built-in prompts have no edit control", async () => {
    renderAt(<Prompts />, "/prompts", "/prompts");
    await screen.findByText("What matters today?");
    expect(screen.queryByRole("button", { name: "Edit Built-in one" })).toBeNull();
  });
});
