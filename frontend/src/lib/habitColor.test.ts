import { describe, expect, it } from "vitest";
import { habitColor, SWATCHES } from "./habitColor";

describe("habitColor", () => {
  it("defaults by polarity and keeps a chosen swatch", () => {
    expect(habitColor({ polarity: "good", color: null })).toBe("green");
    expect(habitColor({ polarity: "bad", color: null })).toBe("red");
    expect(habitColor({ polarity: "bad", color: "blue" })).toBe("blue");
  });

  it("falls back to the polarity default for an unknown name", () => {
    expect(habitColor({ polarity: "good", color: "neon" })).toBe("green");
  });

  it("lists the eight swatches in the backend's order", () => {
    expect(SWATCHES).toEqual(["green", "red", "amber", "blue", "teal", "purple", "pink", "slate"]);
  });
});
