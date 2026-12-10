import { act, fireEvent, render, screen } from "@testing-library/react";
import { useState } from "react";
import { afterEach, describe, expect, it } from "vitest";
import { DictationField } from "./DictationField";

class FakeRecognition {
  static last: FakeRecognition | null = null;
  continuous = false;
  interimResults = true;
  lang = "";
  onresult: ((e: unknown) => void) | null = null;
  onerror: ((e: { error: string }) => void) | null = null;
  onend: (() => void) | null = null;
  constructor() { FakeRecognition.last = this; }
  start() {}
  stop() { this.onend?.(); }
  say(text: string) {
    const result = Object.assign([{ transcript: text }], { isFinal: true });
    this.onresult?.({ resultIndex: 0, results: [result] });
  }
}

function Harness({ initial = "" }: { initial?: string }) {
  const [v, setV] = useState(initial);
  return <DictationField label="Intention" value={v} onChange={setV} multiline />;
}

const w = window as unknown as Record<string, unknown>;

describe("DictationField", () => {
  afterEach(() => { delete w.SpeechRecognition; delete w.webkitSpeechRecognition; });

  it("hides mic when unsupported", () => {
    render(<Harness />);
    expect(screen.getByLabelText("Intention")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Start dictation" })).toBeNull();
  });

  it("appends dictated text with a space", () => {
    w.webkitSpeechRecognition = FakeRecognition;
    render(<Harness initial="hello " />);
    fireEvent.click(screen.getByRole("button", { name: "Start dictation" }));
    expect(screen.getByRole("button", { name: "Stop dictation" })).toBeInTheDocument();
    act(() => FakeRecognition.last!.say("world"));
    expect(screen.getByLabelText("Intention")).toHaveValue("hello world");
  });

  it("shows alert on not-allowed and keeps text", () => {
    w.SpeechRecognition = FakeRecognition;
    render(<Harness initial="typed text" />);
    fireEvent.click(screen.getByRole("button", { name: "Start dictation" }));
    act(() => FakeRecognition.last!.onerror!({ error: "not-allowed" }));
    expect(screen.getByRole("alert")).toHaveTextContent("Microphone access was blocked.");
    expect(screen.getByLabelText("Intention")).toHaveValue("typed text");
    expect(screen.getByRole("button", { name: "Start dictation" })).toBeInTheDocument();
  });
});
