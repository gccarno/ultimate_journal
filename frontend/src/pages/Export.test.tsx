import { fireEvent, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import * as api from "../api";
import { renderAt } from "../test-utils";
import Export from "./Export";

vi.mock("../api");
const m = vi.mocked(api);

beforeEach(() => {
  vi.resetAllMocks();
  vi.useFakeTimers({ toFake: ["Date"] });
  vi.setSystemTime(new Date(2026, 11, 9, 9));
  m.markdownUrl.mockImplementation((s, e) => `/md?${s}&${e}`);
  m.exportMarkdown.mockResolvedValue("# Journal export");
});
afterEach(() => vi.useRealTimers());

describe("Export", () => {
  it("preset last 7 days sets range", () => {
    renderAt(<Export />, "/export", "/export");
    fireEvent.click(screen.getByRole("button", { name: "This month" }));
    expect(screen.getByLabelText("From")).toHaveValue("2026-12-01");
    fireEvent.click(screen.getByRole("button", { name: "Last 7 days" }));
    expect(screen.getByLabelText("From")).toHaveValue("2026-12-03");
    expect(screen.getByLabelText("To")).toHaveValue("2026-12-09");
    expect(screen.getByRole("link", { name: "Download Markdown" })).toHaveAttribute("href", "/md?2026-12-03&2026-12-09");
  });

  it("export copies markdown to clipboard", async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, "clipboard", { value: { writeText }, configurable: true });
    renderAt(<Export />, "/export", "/export");
    fireEvent.click(screen.getByRole("button", { name: "Copy to clipboard" }));
    await waitFor(() => expect(writeText).toHaveBeenCalledWith("# Journal export"));
    expect(m.exportMarkdown).toHaveBeenCalledWith("2026-12-03", "2026-12-09");
    expect(await screen.findByText(/Copied/)).toBeInTheDocument();
  });

  it("restore shows imported counts", async () => {
    m.importJson.mockResolvedValue({ imported: { entries: 4, habits: 2, checkins: 9, thought_records: 1, prompts: 0 } });
    renderAt(<Export />, "/export", "/export");
    const file = new File([JSON.stringify({ version: 1 })], "backup.json", { type: "application/json" });
    fireEvent.change(screen.getByLabelText("Restore from a JSON backup"), { target: { files: [file] } });
    expect(await screen.findByText(/Restored 4 entries, 2 habits, 9 check-ins, 1 thought record/)).toBeInTheDocument();
    expect(m.importJson).toHaveBeenCalledWith({ version: 1 });
  });
});
