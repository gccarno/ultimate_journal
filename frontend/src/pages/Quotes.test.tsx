import { fireEvent, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import * as api from "../api";
import { todayLocal } from "../lib/dates";
import { renderAt } from "../test-utils";
import type { Quote } from "../types";
import Quotes from "./Quotes";

vi.mock("../api");
const m = vi.mocked(api);
const builtin: Quote = { id: "m-1", text: "Look within.", author: "Marcus Aurelius", source: "Meditations 7.59", slot: "morning", builtin: true, active: true };
const mine: Quote = { id: "q1", text: "One day at a time.", author: "", source: "", slot: "both", builtin: false, active: true };

beforeEach(() => {
  vi.resetAllMocks();
  m.listQuotes.mockResolvedValue([builtin, mine]);
  m.createQuote.mockResolvedValue(mine);
  m.patchQuote.mockResolvedValue(mine);
  m.deleteQuote.mockResolvedValue(undefined);
});

describe("Quotes", () => {
  it("adds a quote dated today and clears the form", async () => {
    renderAt(<Quotes />, "/quotes", "/quotes");
    const add = screen.getByRole("button", { name: "Add quote" });
    expect(add).toBeDisabled();
    fireEvent.change(screen.getByLabelText("Quote"), { target: { value: " Know thyself. " } });
    fireEvent.change(screen.getByLabelText("Who said it (optional)"), { target: { value: "Delphi" } });
    fireEvent.change(screen.getByLabelText("For"), { target: { value: "evening" } });
    fireEvent.click(add);
    await waitFor(() => expect(m.createQuote).toHaveBeenCalledWith({
      text: "Know thyself.", author: "Delphi", slot: "evening", start_date: todayLocal(),
    }));
    await waitFor(() => expect(screen.getByLabelText("Quote")).toHaveValue(""));
  });

  it("keeps what you typed when adding fails", async () => {
    m.createQuote.mockRejectedValue(new Error("offline"));
    renderAt(<Quotes />, "/quotes", "/quotes");
    fireEvent.change(screen.getByLabelText("Quote"), { target: { value: "Keep me" } });
    fireEvent.click(screen.getByRole("button", { name: "Add quote" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("offline");
    expect(screen.getByLabelText("Quote")).toHaveValue("Keep me");
  });

  it("edits, pauses and deletes your own, and only shows the built-in ones", async () => {
    renderAt(<Quotes />, "/quotes", "/quotes");
    const item = (await screen.findByText(mine.text)).closest("li")!;
    fireEvent.click(within(item).getByRole("button", { name: "Pause" }));
    await waitFor(() => expect(m.patchQuote).toHaveBeenCalledWith("q1", { active: false }));
    fireEvent.click(within(item).getByRole("button", { name: `Edit ${mine.text}` }));
    fireEvent.change(screen.getByDisplayValue(mine.text), { target: { value: "Changed" } });
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    await waitFor(() => expect(m.patchQuote).toHaveBeenCalledWith("q1", { text: "Changed", author: "", slot: "both" }));
    fireEvent.click(await screen.findByRole("button", { name: `Delete ${mine.text}` }));
    await waitFor(() => expect(m.deleteQuote).toHaveBeenCalledWith("q1"));
    const fixed = screen.getByText(builtin.text).closest("li")!;
    expect(fixed).toHaveTextContent("Marcus Aurelius, Meditations 7.59");
    expect(within(fixed).queryByRole("button")).toBeNull();
  });
});
